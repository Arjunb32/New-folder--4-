package com.festphotobooth.booth.camera

import android.content.Context
import android.hardware.camera2.CaptureRequest
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.concurrent.futures.await
import androidx.core.content.ContextCompat
import java.io.File
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

data class BoothCameraSession(
    val imageCapture: ImageCapture,
    val camera: Camera
) {
    suspend fun captureOriginal(file: File, context: Context): File {
        file.parentFile?.mkdirs()
        val outputOptions = ImageCapture.OutputFileOptions.Builder(file).build()
        val executor = ContextCompat.getMainExecutor(context)
        return imageCapture.takePictureSuspending(outputOptions, executor, file)
    }
}

@OptIn(ExperimentalCamera2Interop::class)
@Composable
fun CameraPreview(
    modifier: Modifier = Modifier,
    useFrontCamera: Boolean = false,
    focusDistanceMeters: Float = 1.5f,
    onReady: (BoothCameraSession) -> Unit,
    onError: (Throwable) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
    }
    AndroidView(
        factory = { previewView },
        modifier = modifier.fillMaxSize()
    )

    LaunchedEffect(context, lifecycleOwner, useFrontCamera, focusDistanceMeters) {
        runCatching {
            val cameraProvider = ProcessCameraProvider.getInstance(context).await()
            cameraProvider.unbindAll()

            val focusDiopters = 1f / focusDistanceMeters.coerceAtLeast(0.25f)
            val previewBuilder = Preview.Builder()
                .setTargetAspectRatio(AspectRatio.RATIO_4_3)
            val captureBuilder = ImageCapture.Builder()
                .setTargetAspectRatio(AspectRatio.RATIO_4_3)
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)

            applyFixedFocus(previewBuilder, focusDiopters)
            applyFixedFocus(captureBuilder, focusDiopters)

            val preview = previewBuilder.build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val imageCapture = captureBuilder.build()
            val selector = CameraSelector.Builder()
                .requireLensFacing(
                    if (useFrontCamera) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
                )
                .build()

            val camera = cameraProvider.bindToLifecycle(
                lifecycleOwner,
                selector,
                preview,
                imageCapture
            )

            BoothCameraSession(imageCapture, camera)
        }.onSuccess(onReady).onFailure(onError)
    }
}

@OptIn(ExperimentalCamera2Interop::class)
private fun applyFixedFocus(builder: Preview.Builder, focusDiopters: Float) {
    val extender = Camera2Interop.Extender(builder)
    extender.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
    extender.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, focusDiopters)
}

@OptIn(ExperimentalCamera2Interop::class)
private fun applyFixedFocus(builder: ImageCapture.Builder, focusDiopters: Float) {
    val extender = Camera2Interop.Extender(builder)
    extender.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
    extender.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, focusDiopters)
}

private suspend fun ImageCapture.takePictureSuspending(
    outputOptions: ImageCapture.OutputFileOptions,
    executor: Executor,
    file: File
): File = suspendCancellableCoroutine { continuation ->
    takePicture(
        outputOptions,
        executor,
        object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                continuation.resume(file)
            }

            override fun onError(exception: ImageCaptureException) {
                continuation.resumeWithException(exception)
            }
        }
    )
}
