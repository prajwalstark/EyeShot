package com.eyeshot.feature.shootmode

import android.content.Context
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File

/** Phone-camera preview used as a framing aid. Owns the CameraX binding for the composition. */
class PhoneCamera(context: Context) {
    val previewView = PreviewView(context).apply {
        // TextureView-backed so the frame can be read back for composition matching.
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FILL_CENTER
    }
    val imageCapture: ImageCapture = ImageCapture.Builder()
        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
        .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY).build())
        .build()
    var error by mutableStateOf<String?>(null)
    var running by mutableStateOf(false)

    fun capture(context: Context, target: File, onSaved: (File) -> Unit, onError: (String) -> Unit) {
        imageCapture.takePicture(
            ImageCapture.OutputFileOptions.Builder(target).build(), ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) = onSaved(target)
                override fun onError(exception: ImageCaptureException) = onError(exception.message ?: "Capture failed")
            },
        )
    }
}

@Composable
fun rememberPhoneCamera(enabled: Boolean): PhoneCamera {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val cam = remember { PhoneCamera(context) }
    DisposableEffect(enabled, owner) {
        var provider: ProcessCameraProvider? = null
        if (enabled) {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                try {
                    val p = future.get()
                    provider = p
                    val preview = Preview.Builder()
                        .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY).build())
                        .build().also { it.setSurfaceProvider(cam.previewView.surfaceProvider) }
                    p.unbindAll()
                    p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, cam.imageCapture)
                    cam.running = true
                    cam.error = null
                } catch (e: Exception) {
                    Log.w("EyeShot", "Camera bind failed", e)
                    cam.error = "Couldn't open the phone camera: ${e.message}"
                    cam.running = false
                }
            }, ContextCompat.getMainExecutor(context))
        }
        onDispose { provider?.unbindAll(); cam.running = false }
    }
    return cam
}
