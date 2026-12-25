package com.liquidglass.timer.alarm

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Size
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.math.abs

/**
 * Lightweight dependency-free Camera2 front-camera single-frame capturer triggered when
 * an alarm is dismissed. Captures an upright, front-mirrored wake-up verification photo
 * into private app storage (`filesDir/alarm_logs/wake_<id>.jpg`) with a strict 2.2s
 * timeout so alarm dismissal never stalls even on devices without a front camera.
 */
object FrontCameraWakeCapture {
    private const val TAG = "FrontCameraWakeCapture"
    private const val CAPTURE_TIMEOUT_MS = 2_200L

    fun hasCameraPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun captureWakePhoto(context: Context, outputFile: File): String? {
        if (!hasCameraPermission(context)) {
            Log.i(TAG, "Skipping wake photo: CAMERA permission not granted")
            return null
        }

        return withContext(Dispatchers.IO) {
            withTimeoutOrNull(CAPTURE_TIMEOUT_MS) {
                captureSingleFrameInternal(context.applicationContext, outputFile)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun captureSingleFrameInternal(context: Context, outputFile: File): String? {
        val manager = context.getSystemService(CameraManager::class.java) ?: return null
        val (cameraId, characteristics) = pickFrontOrFallbackCamera(manager) ?: run {
            Log.w(TAG, "No usable camera found for wake photo")
            return null
        }

        val isFront = characteristics.get(CameraCharacteristics.LENS_FACING) ==
            CameraCharacteristics.LENS_FACING_FRONT
        val sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
        val streamMap = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val jpegSize = pickCompactJpegSize(streamMap?.getOutputSizes(ImageFormat.JPEG))

        val thread = HandlerThread("EomddokddakWakeCam").apply { start() }
        val handler = Handler(thread.looper)
        var cameraDevice: CameraDevice? = null
        var captureSession: CameraCaptureSession? = null
        val imageReader = ImageReader.newInstance(jpegSize.width, jpegSize.height, ImageFormat.JPEG, 2)

        return try {
            cameraDevice = openCameraSuspend(manager, cameraId, handler) ?: return null
            val device = cameraDevice

            val rawBytes = suspendCancellableCoroutine<ByteArray?> { cont ->
                var resumed = false
                fun finishOnce(bytes: ByteArray?) {
                    if (!resumed && cont.isActive) {
                        resumed = true
                        cont.resume(bytes)
                    }
                }

                imageReader.setOnImageAvailableListener({ reader ->
                    val image = runCatching { reader.acquireLatestImage() }.getOrNull()
                    if (image != null) {
                        val bytes = try {
                            val buffer = image.planes[0].buffer
                            ByteArray(buffer.remaining()).also { buffer.get(it) }
                        } finally {
                            image.close()
                        }
                        finishOnce(bytes)
                    }
                }, handler)

                val stateCallback = object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        captureSession = session
                        try {
                            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                                addTarget(imageReader.surface)
                                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                                set(CaptureRequest.JPEG_QUALITY, 82.toByte())
                            }
                            // Brief warm-up delay lets AE settle on real hardware & virtual AVD cameras
                            handler.postDelayed({
                                if (!resumed) {
                                    runCatching { session.capture(builder.build(), null, handler) }
                                        .onFailure { finishOnce(null) }
                                }
                            }, 280L)
                        } catch (e: Exception) {
                            Log.w(TAG, "Capture request failed: ${e.message}")
                            finishOnce(null)
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        Log.w(TAG, "CameraCaptureSession configuration failed")
                        finishOnce(null)
                    }
                }

                try {
                    val sessionConfig = SessionConfiguration(
                        SessionConfiguration.SESSION_REGULAR,
                        listOf(OutputConfiguration(imageReader.surface)),
                        { runnable -> handler.post(runnable) },
                        stateCallback
                    )
                    device.createCaptureSession(sessionConfig)
                } catch (e: Exception) {
                    Log.w(TAG, "createCaptureSession failed: ${e.message}")
                    finishOnce(null)
                }
            }

            if (rawBytes == null || rawBytes.isEmpty()) return null

            saveUprightJpeg(
                rawBytes = rawBytes,
                outputFile = outputFile,
                sensorOrientation = sensorOrientation,
                mirrorHorizontally = isFront
            )
            outputFile.absolutePath
        } catch (e: Exception) {
            Log.w(TAG, "Front camera capture aborted: ${e.message}")
            null
        } finally {
            runCatching { captureSession?.close() }
            runCatching { cameraDevice?.close() }
            runCatching { imageReader.close() }
            runCatching { thread.quitSafely() }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun openCameraSuspend(
        manager: CameraManager,
        cameraId: String,
        handler: Handler
    ): CameraDevice? = suspendCancellableCoroutine { cont ->
        var resumed = false
        fun finishOnce(dev: CameraDevice?) {
            if (!resumed && cont.isActive) {
                resumed = true
                cont.resume(dev)
            }
        }
        try {
            manager.openCamera(
                cameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        finishOnce(camera)
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        camera.close()
                        finishOnce(null)
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        camera.close()
                        finishOnce(null)
                    }
                },
                handler
            )
        } catch (e: Exception) {
            Log.w(TAG, "openCamera failed: ${e.message}")
            finishOnce(null)
        }
    }

    private fun pickFrontOrFallbackCamera(
        manager: CameraManager
    ): Pair<String, CameraCharacteristics>? {
        val ids = runCatching { manager.cameraIdList }.getOrNull() ?: return null
        var fallback: Pair<String, CameraCharacteristics>? = null
        for (id in ids) {
            val chars = runCatching { manager.getCameraCharacteristics(id) }.getOrNull() ?: continue
            val facing = chars.get(CameraCharacteristics.LENS_FACING)
            if (facing == CameraCharacteristics.LENS_FACING_FRONT) {
                return id to chars
            }
            if (fallback == null) {
                fallback = id to chars
            }
        }
        return fallback
    }

    private fun pickCompactJpegSize(sizes: Array<Size>?): Size {
        if (sizes.isNullOrEmpty()) return Size(640, 480)
        // Prefer a compact photo around 640~960px long edge for fast capture and small disk footprint
        return sizes.minByOrNull { size ->
            val longEdge = maxOf(size.width, size.height)
            abs(longEdge - 720)
        } ?: Size(640, 480)
    }

    private fun saveUprightJpeg(
        rawBytes: ByteArray,
        outputFile: File,
        sensorOrientation: Int,
        mirrorHorizontally: Boolean
    ) {
        outputFile.parentFile?.mkdirs()
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
        if (decoded == null) {
            outputFile.writeBytes(rawBytes)
            return
        }
        val transformed = try {
            val matrix = Matrix()
            if (sensorOrientation != 0) {
                matrix.postRotate(sensorOrientation.toFloat())
            }
            if (mirrorHorizontally) {
                matrix.postScale(-1f, 1f)
            }
            if (matrix.isIdentity) {
                decoded
            } else {
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            }
        } catch (_: Exception) {
            decoded
        }
        try {
            FileOutputStream(outputFile).use { fos ->
                transformed.compress(Bitmap.CompressFormat.JPEG, 84, fos)
            }
        } finally {
            if (transformed !== decoded) transformed.recycle()
            decoded.recycle()
        }
    }
}
