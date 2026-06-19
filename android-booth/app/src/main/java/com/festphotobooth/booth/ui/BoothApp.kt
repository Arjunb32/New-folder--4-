package com.festphotobooth.booth.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import com.festphotobooth.booth.BoothScreen
import com.festphotobooth.booth.BoothUiState
import com.festphotobooth.booth.BoothViewModel
import com.festphotobooth.booth.camera.CameraPreview
import com.festphotobooth.booth.model.LocalSessionMetadata
import com.festphotobooth.booth.model.PhotoPackage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun BoothApp(viewModel: BoothViewModel) {
    val state = viewModel.uiState

    when (state.screen) {
        BoothScreen.RECOVERY -> RecoveryScreen(
            state = state,
            onResume = viewModel::resumeRecoveredSession,
            onCancel = viewModel::markRecoveredCancelled,
            onContinue = viewModel::completeCameraSetup
        )

        BoothScreen.CAMERA_SETUP -> CameraSetupScreen(
            onCameraReady = {},
            onCameraError = viewModel::showCameraFailure,
            onConfirm = viewModel::completeCameraSetup
        )

        BoothScreen.PACKAGE_SELECTION -> PackageSelectionScreen(
            state = state,
            onPackageSelected = viewModel::selectPackage,
            onSlideshowConsent = viewModel::setSlideshowConsent,
            onStartOnline = viewModel::startOnlinePaymentPlaceholder,
            onManualCash = viewModel::startManualCashSession,
            onOfflineUpi = viewModel::startOfflineUpiSession,
            onVerifyPin = viewModel::verifyOperatorPin
        )

        BoothScreen.PAYMENT -> PaymentScreen(
            state = state,
            onManualCash = viewModel::startManualCashSession,
            onRestart = viewModel::retryFromError
        )

        BoothScreen.CAPTURE -> CaptureScreen(
            state = state,
            onCameraReady = viewModel::startCaptureSequence,
            onCameraError = viewModel::showCameraFailure
        )

        BoothScreen.REVIEW -> ReviewScreen(
            state = state,
            onRetake = viewModel::requestFreeRetake,
            onKeep = viewModel::keepPhotos
        )

        BoothScreen.FINAL -> FinalScreen(state = state, onNext = viewModel::completeCameraSetup)

        BoothScreen.ERROR -> ErrorScreen(
            title = state.errorTitle,
            message = state.errorMessage,
            onRetry = viewModel::retryFromError
        )
    }
}

@Composable
private fun CameraSetupScreen(
    onCameraReady: () -> Unit,
    onCameraError: (Throwable) -> Unit,
    onConfirm: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        CameraPreview(
            onReady = { onCameraReady() },
            onError = onCameraError
        )
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            color = Color.White.copy(alpha = 0.94f)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Camera setup", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Focus is locked for booth distance.", modifier = Modifier.padding(top = 4.dp))
                Button(
                    onClick = onConfirm,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null)
                    Text("Confirm setup", modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PackageSelectionScreen(
    state: BoothUiState,
    onPackageSelected: (PhotoPackage) -> Unit,
    onSlideshowConsent: (Boolean) -> Unit,
    onStartOnline: () -> Unit,
    onManualCash: () -> Unit,
    onOfflineUpi: () -> Unit,
    onVerifyPin: (String) -> Boolean
) {
    var showOperatorDialog by remember { mutableStateOf(false) }
    var operatorUnlocked by remember { mutableStateOf(false) }

    if (showOperatorDialog) {
        OperatorPinDialog(
            onVerifyPin = onVerifyPin,
            onDismiss = { showOperatorDialog = false },
            onAccepted = {
                operatorUnlocked = true
                showOperatorDialog = false
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Select package", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("Booth ${state.boothCode}", color = Color.DarkGray)
                }
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .combinedClickable(
                            onClick = {},
                            onLongClick = { showOperatorDialog = true }
                        )
                )
            }

            Spacer(Modifier.height(20.dp))

            state.packages.forEach { item ->
                PackageRow(
                    item = item,
                    selected = state.selectedPackage?.packageId == item.packageId,
                    onClick = { onPackageSelected(item) }
                )
                Spacer(Modifier.height(10.dp))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = state.slideshowConsent, onCheckedChange = onSlideshowConsent)
                Text("Allow these photos on the fest slideshow")
            }
        }

        Column {
            Button(
                onClick = onStartOnline,
                enabled = state.selectedPackage != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Payments, contentDescription = null)
                Text("Pay with UPI", modifier = Modifier.padding(start = 8.dp))
            }

            AnimatedVisibility(operatorUnlocked) {
                Column(Modifier.padding(top = 12.dp)) {
                    OutlinedButton(onClick = onManualCash, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Lock, contentDescription = null)
                        Text("Cash verified", modifier = Modifier.padding(start = 8.dp))
                    }
                    OutlinedButton(
                        onClick = onOfflineUpi,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null)
                        Text("Offline UPI verified", modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PackageRow(item: PhotoPackage, selected: Boolean, onClick: () -> Unit) {
    val borderColor = if (selected) Color(0xFF0B7A75) else Color(0xFFD0D5DD)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("${item.photoCount} photos - ${item.countdownSeconds}s countdown - ${item.delaySeconds}s delay")
        }
        Text("INR ${item.amount}", fontWeight = FontWeight.Bold, fontSize = 22.sp)
    }
}

@Composable
private fun PaymentScreen(state: BoothUiState, onManualCash: () -> Unit, onRestart: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(54.dp))
        Text("Payment", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 16.dp))
        Text(state.paymentMessage, modifier = Modifier.padding(top = 12.dp))
        if (state.paymentUrl == null) {
            CircularProgressIndicator(modifier = Modifier.padding(top = 24.dp))
        }
        Button(onClick = onManualCash, modifier = Modifier.fillMaxWidth().padding(top = 24.dp)) {
            Icon(Icons.Default.Lock, contentDescription = null)
            Text("Operator cash mode", modifier = Modifier.padding(start = 8.dp))
        }
        TextButton(onClick = onRestart, modifier = Modifier.padding(top = 8.dp)) {
            Text("Restart")
        }
    }
}

@Composable
private fun CaptureScreen(
    state: BoothUiState,
    onCameraReady: (com.festphotobooth.booth.camera.BoothCameraSession) -> Unit,
    onCameraError: (Throwable) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        CameraPreview(
            onReady = onCameraReady,
            onError = onCameraError
        )

        if (state.flashVisible) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.65f))
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.58f))
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = state.captureInstruction.ifEmpty { "Get ready!" },
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            if (state.currentPhotoIndex > 0 && state.activeMetadata != null) {
                Text(
                    text = "Photo ${state.currentPhotoIndex} of ${state.activeMetadata.photoCount}",
                    color = Color.White,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        state.countdownValue?.let {
            Text(
                text = it.toString(),
                color = Color.White,
                fontSize = 120.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}

@Composable
private fun ReviewScreen(state: BoothUiState, onRetake: () -> Unit, onKeep: () -> Unit) {
    val metadata = state.activeMetadata
    val paths = photoPaths(metadata)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp)
    ) {
        Text("Review photos", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Token ${metadata?.token.orEmpty()}", modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(16.dp))

        LazyColumn(modifier = Modifier.weight(1f)) {
            items(paths) { path ->
                LocalPhotoThumbnail(path)
                Spacer(Modifier.height(12.dp))
            }
        }

        val canRetake = metadata?.freeRetakeUsed == false
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = onRetake,
                enabled = canRetake,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null)
                Text("Retake", modifier = Modifier.padding(start = 8.dp))
            }
            Button(onClick = onKeep, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Check, contentDescription = null)
                Text("Keep photos", modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun FinalScreen(state: BoothUiState, onNext: () -> Unit) {
    val metadata = state.activeMetadata
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(64.dp), tint = Color(0xFF0B7A75))
        Text("Done", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
        Text("Print token", modifier = Modifier.padding(top = 24.dp))
        Text(metadata?.token.orEmpty(), fontSize = 54.sp, fontWeight = FontWeight.Bold)
        HorizontalDivider(Modifier.padding(vertical = 20.dp))
        Text("Gallery code")
        Text(metadata?.galleryToken.orEmpty(), fontWeight = FontWeight.Bold)
        Button(onClick = onNext, modifier = Modifier.fillMaxWidth().padding(top = 28.dp)) {
            Icon(Icons.Default.PhotoCamera, contentDescription = null)
            Text("Next guest", modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun RecoveryScreen(
    state: BoothUiState,
    onResume: (LocalSessionMetadata) -> Unit,
    onCancel: (LocalSessionMetadata) -> Unit,
    onContinue: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp)
    ) {
        Text("Recovery", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Pending local sessions need operator review.", modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(16.dp))
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(state.recoverySessions) { session ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    tonalElevation = 1.dp
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(session.token, fontWeight = FontWeight.Bold)
                        Text(session.sessionId)
                        Text("Upload: ${session.uploadStatus}")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
                            Button(onClick = { onResume(session) }) {
                                Icon(Icons.Default.Refresh, contentDescription = null)
                                Text("Resume", modifier = Modifier.padding(start = 8.dp))
                            }
                            OutlinedButton(onClick = { onCancel(session) }) {
                                Text("Cancel")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
        OutlinedButton(onClick = onContinue, modifier = Modifier.fillMaxWidth()) {
            Text("Continue to booth")
        }
    }
}

@Composable
private fun ErrorScreen(title: String, message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(56.dp), tint = Color(0xFFB42318))
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
        Text(message, modifier = Modifier.padding(top = 10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 24.dp)) {
            Button(onClick = onRetry) {
                Icon(Icons.Default.Refresh, contentDescription = null)
                Text("Retry", modifier = Modifier.padding(start = 8.dp))
            }
            OutlinedButton(onClick = {}) {
                Icon(Icons.Default.Lock, contentDescription = null)
                Text("Call operator", modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun OperatorPinDialog(
    onVerifyPin: (String) -> Boolean,
    onDismiss: () -> Unit,
    onAccepted: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var rejected by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Operator PIN") },
        text = {
            OutlinedTextField(
                value = pin,
                onValueChange = {
                    pin = it.take(8)
                    rejected = false
                },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                isError = rejected,
                supportingText = {
                    if (rejected) Text("Invalid PIN")
                }
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    if (onVerifyPin(pin)) {
                        onAccepted()
                    } else {
                        rejected = true
                    }
                }
            ) {
                Text("Unlock")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun LocalPhotoThumbnail(path: String) {
    val image by produceState<androidx.compose.ui.graphics.ImageBitmap?>(initialValue = null, path) {
        value = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(path)?.asImageBitmap()
        }
    }

    if (image != null) {
        Image(
            bitmap = image!!,
            contentDescription = null,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop
        )
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFFE5E7EB)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.CameraAlt, contentDescription = null)
        }
    }
}

@Composable
private fun photoPaths(metadata: LocalSessionMetadata?): List<String> {
    val context = LocalContext.current
    if (metadata == null) return emptyList()
    val sessionDir = File(
        context.getExternalFilesDir(null),
        "photo-booth/${metadata.eventId}/sessions/${metadata.sessionId}"
    )
    return metadata.localFiles.map { File(sessionDir, it).absolutePath }
}
