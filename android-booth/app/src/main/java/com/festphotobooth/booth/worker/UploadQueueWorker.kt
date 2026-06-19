package com.festphotobooth.booth.worker

import android.content.Context
import android.graphics.BitmapFactory
import androidx.core.net.toUri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.festphotobooth.booth.BuildConfig
import com.festphotobooth.booth.data.LocalSessionStore
import com.festphotobooth.booth.model.LocalSessionMetadata
import com.festphotobooth.booth.model.UploadStatuses
import com.google.firebase.storage.FirebaseStorage
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class UploadQueueWorker(
    context: Context,
    workerParameters: WorkerParameters
) : CoroutineWorker(context, workerParameters) {
    private val store = LocalSessionStore(context, BuildConfig.EVENT_ID)
    private val storage = FirebaseStorage.getInstance().reference
    private val backendClient = BackendClient(BuildConfig.BACKEND_BASE_URL)

    override suspend fun doWork(): Result {
        val pending = store.scanRecoverableSessions()
            .filter { it.localFiles.isNotEmpty() && it.uploadStatus != UploadStatuses.UPLOADED }

        if (pending.isEmpty()) return Result.success()

        return runCatching {
            pending.forEach { uploadSession(it) }
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }

    private suspend fun uploadSession(metadata: LocalSessionMetadata) {
        store.markUploadStatus(metadata.sessionId, UploadStatuses.UPLOADING)
        val sessionDir = store.sessionDir(metadata.sessionId)

        val uploaded = metadata.localFiles.mapIndexed { index, fileName ->
            val file = File(sessionDir, fileName)
            require(file.exists()) { "Missing local capture file: ${file.absolutePath}" }

            val remotePath = "events/${metadata.eventId}/sessions/${metadata.sessionId}/originals/${file.name}"
            val downloadUrl = uploadOriginalIfMissing(file, remotePath)

            val dimensions = imageDimensions(file)
            UploadedPhotoPayload(
                photoId = "photo_${index + 1}",
                index = index + 1,
                originalUrl = downloadUrl,
                previewUrl = downloadUrl,
                localFileName = file.name,
                width = dimensions.first,
                height = dimensions.second,
                sizeBytes = file.length(),
                filter = "normal",
                approvedForSlideshow = metadata.slideshowAllowed,
                replacedByRetake = false
            )
        }

        val accepted = backendClient.uploadComplete(
            metadata = metadata,
            photos = uploaded
        )

        if (!accepted) {
            store.markUploadStatus(metadata.sessionId, UploadStatuses.UPLOAD_FAILED)
            error("Backend did not accept upload-complete for ${metadata.sessionId}")
        }

        store.markUploadStatus(metadata.sessionId, UploadStatuses.UPLOADED)
    }

    private fun imageDimensions(file: File): Pair<Int, Int> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        return options.outWidth to options.outHeight
    }

    private suspend fun uploadOriginalIfMissing(file: File, remotePath: String): String {
        val ref = storage.child(remotePath)
        val exists = runCatching { ref.metadata.await() }.isSuccess
        if (!exists) {
            ref.putFile(file.toUri()).await()
        }
        return ref.downloadUrl.await().toString()
    }
}

object UploadQueueScheduler {
    private const val WORK_NAME = "fest-photo-booth-upload-queue"

    fun enqueue(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<UploadQueueWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.LINEAR, 2, TimeUnit.MINUTES)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }
}

private class BackendClient(
    private val baseUrl: String
) {
    private val json = Json { encodeDefaults = true }

    suspend fun uploadComplete(metadata: LocalSessionMetadata, photos: List<UploadedPhotoPayload>): Boolean =
        withContext(Dispatchers.IO) {
            val normalizedBase = baseUrl.trimEnd('/')
            val url = URL("$normalizedBase/sessions/${metadata.sessionId}/upload-complete")
            val payload = json.encodeToString(
                UploadCompletePayload(
                    eventId = metadata.eventId,
                    token = metadata.token,
                    galleryToken = metadata.galleryToken,
                    galleryPin = metadata.galleryPin,
                    paymentMode = metadata.paymentMode,
                    slideshowAllowed = metadata.slideshowAllowed,
                    packageId = metadata.packageId,
                    amount = metadata.amount,
                    photoCount = metadata.photoCount,
                    photos = photos
                )
            )

            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }

            connection.outputStream.use { stream ->
                stream.write(payload.toByteArray())
            }

            val code = connection.responseCode
            connection.disconnect()
            code in 200..299
        }
}

@Serializable
private data class UploadCompletePayload(
    val eventId: String,
    val token: String,
    val galleryToken: String,
    val galleryPin: String,
    val paymentMode: String,
    val slideshowAllowed: Boolean,
    val packageId: String,
    val amount: Int,
    val photoCount: Int,
    val photos: List<UploadedPhotoPayload>
)

@Serializable
private data class UploadedPhotoPayload(
    val photoId: String,
    val index: Int,
    val originalUrl: String,
    val previewUrl: String,
    val localFileName: String,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val filter: String,
    val approvedForSlideshow: Boolean,
    val replacedByRetake: Boolean
)
