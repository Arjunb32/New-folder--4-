package com.festphotobooth.booth

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.festphotobooth.booth.camera.BoothCameraSession
import com.festphotobooth.booth.data.FirebaseBoothRepository
import com.festphotobooth.booth.data.LocalSessionStore
import com.festphotobooth.booth.data.SessionIdFactory
import com.festphotobooth.booth.data.StorageCheck
import com.festphotobooth.booth.data.StorageGuard
import com.festphotobooth.booth.model.BoothSession
import com.festphotobooth.booth.model.LocalSessionMetadata
import com.festphotobooth.booth.model.PaymentModes
import com.festphotobooth.booth.model.PhotoPackage
import com.festphotobooth.booth.model.UploadStatuses
import com.festphotobooth.booth.worker.UploadQueueScheduler
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.security.MessageDigest
import java.time.OffsetDateTime
import java.time.ZoneId
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class BoothScreen {
    RECOVERY,
    CAMERA_SETUP,
    PACKAGE_SELECTION,
    PAYMENT,
    CAPTURE,
    REVIEW,
    FINAL,
    ERROR
}

data class BoothUiState(
    val screen: BoothScreen = BoothScreen.CAMERA_SETUP,
    val eventId: String = BuildConfig.EVENT_ID,
    val boothCode: String = BuildConfig.BOOTH_CODE,
    val packages: List<PhotoPackage> = emptyList(),
    val selectedPackage: PhotoPackage? = null,
    val slideshowConsent: Boolean = true,
    val activeMetadata: LocalSessionMetadata? = null,
    val activeRemoteSession: BoothSession? = null,
    val recoverySessions: List<LocalSessionMetadata> = emptyList(),
    val currentPhotoIndex: Int = 0,
    val countdownValue: Int? = null,
    val captureInstruction: String = "",
    val capturedFiles: List<String> = emptyList(),
    val flashVisible: Boolean = false,
    val storageCheck: StorageCheck? = null,
    val paymentUrl: String? = null,
    val paymentMessage: String = "Waiting for payment...",
    val isBusy: Boolean = false,
    val errorTitle: String = "",
    val errorMessage: String = ""
)

class BoothViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val deviceId = Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
        ?: "booth-phone-unknown"
    private val store = LocalSessionStore(appContext, BuildConfig.EVENT_ID)
    private val idFactory = SessionIdFactory(appContext, BuildConfig.BOOTH_CODE)
    private val repository = FirebaseBoothRepository(FirebaseFirestore.getInstance(), BuildConfig.EVENT_ID)

    private var activeListener: ListenerRegistration? = null
    private var captureJob: Job? = null

    var uiState by mutableStateOf(BoothUiState())
        private set

    init {
        loadRecoverableSessions()
        loadPackages()
    }

    fun loadPackages() {
        viewModelScope.launch {
            val packages = runCatching { repository.activePackages() }
                .getOrElse { fallbackPackages() }
                .ifEmpty { fallbackPackages() }

            uiState = uiState.copy(packages = packages)
        }
    }

    fun loadRecoverableSessions() {
        viewModelScope.launch {
            val recovery = store.scanRecoverableSessions()
            uiState = uiState.copy(
                recoverySessions = recovery,
                screen = if (recovery.isNotEmpty()) BoothScreen.RECOVERY else uiState.screen
            )
        }
    }

    fun checkPendingPaidSessions() {
        viewModelScope.launch {
            val pending = runCatching { repository.pendingPaidSessionsForDevice(deviceId) }
                .getOrDefault(emptyList())
            val next = pending.firstOrNull() ?: return@launch
            onRemoteSessionPaid(next)
        }
    }

    fun selectPackage(photoPackage: PhotoPackage) {
        uiState = uiState.copy(selectedPackage = photoPackage)
    }

    fun setSlideshowConsent(value: Boolean) {
        uiState = uiState.copy(slideshowConsent = value)
    }

    fun completeCameraSetup() {
        uiState = uiState.copy(screen = BoothScreen.PACKAGE_SELECTION)
    }

    fun startOnlinePaymentPlaceholder() {
        val selected = uiState.selectedPackage ?: return showError(
            title = "No package selected",
            message = "Choose a package before starting payment."
        )
        val storageCheck = StorageGuard.check(store.availableBytes())
        if (storageCheck.blocked) {
            showStorageBlocked(storageCheck)
            return
        }

        uiState = uiState.copy(
            screen = BoothScreen.PAYMENT,
            selectedPackage = selected,
            storageCheck = storageCheck,
            paymentUrl = null,
            paymentMessage = "Payment service unavailable. Call the operator."
        )
    }

    fun startManualCashSession() {
        startLocalSession(PaymentModes.CASH)
    }

    fun startOfflineUpiSession() {
        startLocalSession(PaymentModes.OFFLINE_UPI)
    }

    fun retryFromError() {
        uiState = uiState.copy(screen = BoothScreen.PACKAGE_SELECTION, errorTitle = "", errorMessage = "")
    }

    fun showCameraFailure(error: Throwable) {
        showError(
            title = "Camera initialization failed",
            message = error.message ?: "The camera could not start. Retry or call the operator."
        )
    }

    fun verifyOperatorPin(pin: String): Boolean {
        return sha256(pin) == BuildConfig.OPERATOR_PIN_SHA256.lowercase()
    }

    fun resumeRecoveredSession(metadata: LocalSessionMetadata) {
        uiState = uiState.copy(
            activeMetadata = metadata,
            selectedPackage = uiState.packages.firstOrNull { it.packageId == metadata.packageId },
            capturedFiles = metadata.localFiles,
            screen = if (metadata.localFiles.isEmpty()) BoothScreen.CAPTURE else BoothScreen.REVIEW
        )
    }

    fun markRecoveredCancelled(metadata: LocalSessionMetadata) {
        viewModelScope.launch {
            store.markUploadStatus(metadata.sessionId, "cancelled")
            loadRecoverableSessions()
        }
    }

    fun startCaptureSequence(cameraSession: BoothCameraSession) {
        if (captureJob?.isActive == true) return
        val metadata = uiState.activeMetadata ?: return
        captureJob = viewModelScope.launch {
            runCatching {
                captureSession(metadata, cameraSession)
            }.onFailure { error ->
                showError(
                    title = "Camera failure",
                    message = error.message ?: "The camera could not capture the photos. Call the operator."
                )
            }
        }
    }

    fun keepPhotos() {
        val metadata = uiState.activeMetadata ?: return
        UploadQueueScheduler.enqueue(appContext)
        uiState = uiState.copy(
            screen = BoothScreen.FINAL,
            activeMetadata = metadata.copy(uploadStatus = UploadStatuses.PENDING_UPLOAD)
        )
    }

    fun requestFreeRetake() {
        val metadata = uiState.activeMetadata ?: return
        if (metadata.freeRetakeUsed) {
            showError(
                title = "Operator PIN required",
                message = "The free retake has already been used. Call the operator for an override."
            )
            return
        }

        viewModelScope.launch {
            val preserved = store.preserveCurrentOriginalsForRetake(metadata)
            val updated = preserved.copy(
                retakesUsed = preserved.retakesUsed + 1,
                freeRetakeUsed = true,
                uploadStatus = UploadStatuses.PENDING_UPLOAD
            )
            store.writeMetadata(updated)
            uiState = uiState.copy(
                activeMetadata = updated,
                capturedFiles = emptyList(),
                currentPhotoIndex = 0,
                countdownValue = null,
                screen = BoothScreen.CAPTURE
            )
        }
    }

    private fun startLocalSession(paymentMode: String) {
        val selected = uiState.selectedPackage ?: return showError(
            title = "No package selected",
            message = "Choose a package before starting a manual session."
        )
        val storageCheck = StorageGuard.check(store.availableBytes())
        if (storageCheck.blocked) {
            showStorageBlocked(storageCheck)
            return
        }

        val sessionId = idFactory.newLocalSessionId()
        val metadata = LocalSessionMetadata(
            sessionId = sessionId,
            eventId = BuildConfig.EVENT_ID,
            packageId = selected.packageId,
            amount = selected.amount,
            paymentMode = paymentMode,
            photoCount = selected.photoCount,
            capturedAt = nowIso(),
            uploadStatus = UploadStatuses.PENDING_UPLOAD,
            token = idFactory.nextLocalToken(),
            galleryToken = idFactory.galleryToken(),
            galleryPin = idFactory.galleryPin(),
            slideshowAllowed = uiState.slideshowConsent,
            delaySeconds = selected.delaySeconds,
            countdownSeconds = selected.countdownSeconds,
            syncStatus = "pending"
        )

        viewModelScope.launch {
            store.ensureSessionDirectory(sessionId)
            store.writeMetadata(metadata)
            uiState = uiState.copy(
                activeMetadata = metadata,
                capturedFiles = emptyList(),
                storageCheck = storageCheck,
                screen = BoothScreen.CAPTURE
            )
        }
    }

    private suspend fun captureSession(metadata: LocalSessionMetadata, cameraSession: BoothCameraSession) {
        val capturedNames = mutableListOf<String>()

        for (index in 1..metadata.photoCount) {
            uiState = uiState.copy(
                currentPhotoIndex = index,
                captureInstruction = "Photo $index of ${metadata.photoCount}",
                countdownValue = null,
                flashVisible = false
            )

            for (count in metadata.countdownSeconds downTo 1) {
                uiState = uiState.copy(
                    countdownValue = count,
                    captureInstruction = "Smile!"
                )
                delay(1000L)
            }

            uiState = uiState.copy(
                countdownValue = null,
                flashVisible = true,
                captureInstruction = "Saving photo $index..."
            )

            val file = store.originalFile(metadata.sessionId, index)
            cameraSession.captureOriginal(file, appContext)
            capturedNames.add(file.name)

            val partial = metadata.copy(
                localFiles = capturedNames.toList(),
                capturedAt = nowIso(),
                uploadStatus = UploadStatuses.PENDING_UPLOAD
            )
            store.writeMetadata(partial)

            uiState = uiState.copy(
                capturedFiles = capturedNames.toList(),
                flashVisible = false,
                captureInstruction = "Saved"
            )

            if (index < metadata.photoCount) {
                delay(metadata.delaySeconds * 1000L)
            }
        }

        val completed = metadata.copy(
            localFiles = capturedNames.toList(),
            capturedAt = nowIso(),
            uploadStatus = UploadStatuses.PENDING_UPLOAD
        )
        store.writeMetadata(completed)
        uiState = uiState.copy(
            activeMetadata = completed,
            currentPhotoIndex = 0,
            countdownValue = null,
            captureInstruction = "Processing your photos...",
            screen = BoothScreen.REVIEW
        )
    }

    private fun onRemoteSessionPaid(session: BoothSession) {
        uiState = uiState.copy(
            activeRemoteSession = session,
            paymentMessage = "Paid! Get ready!",
            screen = BoothScreen.CAPTURE
        )
    }

    private fun showStorageBlocked(storageCheck: StorageCheck) {
        uiState = uiState.copy(
            storageCheck = storageCheck,
            screen = BoothScreen.ERROR,
            errorTitle = "Storage full",
            errorMessage = "Only ${storageCheck.availableMb} MB is free. Call the operator before starting another session."
        )
    }

    private fun showError(title: String, message: String) {
        uiState = uiState.copy(
            screen = BoothScreen.ERROR,
            errorTitle = title,
            errorMessage = message
        )
    }

    private fun fallbackPackages(): List<PhotoPackage> = listOf(
        PhotoPackage(
            packageId = "P2",
            name = "3 Photo Pack",
            amount = 10,
            currency = "INR",
            photoCount = 3,
            delaySeconds = 5,
            countdownSeconds = 3,
            freeRetakes = 1,
            outputType = "collage",
            active = true,
            displayOrder = 2
        )
    )

    private fun nowIso(): String = OffsetDateTime.now(ZoneId.of("Asia/Kolkata")).toString()

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    override fun onCleared() {
        activeListener?.remove()
        captureJob?.cancel()
        super.onCleared()
    }
}
