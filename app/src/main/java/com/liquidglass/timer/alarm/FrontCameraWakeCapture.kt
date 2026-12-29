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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume

/**
 * Lightweight dependency-free Camera2 front-camera single-frame capturer triggered when
 * an alarm is dismissed. Captures an upright, front-mirrored wake-up verification photo
 * into private app storage (`filesDir/alarm_logs/wake_<id>.jpg`) with a strict 2.2s
 * timeout so alarm dismissal never stalls even on devices without a front camera.
 *
 * Uses the widest front lens/supported lowest zoom ratio (including < 1.0 ultra-wide)
 * when available, matching JPEG size to the sensor aspect to avoid unnecessary crop,
 * and safely falls back to standard 1.0x front capture on unsupported/error paths.
 */
object FrontCameraWakeCapture {
    private const val TAG = "FrontCameraWakeCapture"
    private const val CAPTURE_TIMEOUT_MS = 2_200L

    private data class CameraEntry(
        val descriptor: FrontCameraDescriptor,
        val characteristics: CameraCharacteristics
    )

    private data class CaptureAttempt(
        val entry: CameraEntry,
        val zoomRatio: Float?
    )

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
                captureWithWidestFrontFallback(context.applicationContext, outputFile)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun captureWithWidestFrontFallback(context: Context, outputFile: File): String? {
        val manager = context.getSystemService(CameraManager::class.java) ?: return null
        val entries = readCameraEntries(manager)
        if (entries.isEmpty()) {
            Log.w(TAG, "No usable camera found for wake photo")
            return null
        }

        val primary = FrontCameraOpticsPolicy.selectCamera(entries.map { it.descriptor }) ?: return null
        val standard = FrontCameraOpticsPolicy.selectStandardFallback(entries.map { it.descriptor })
        val attempts = ArrayList<CaptureAttempt>(2)
        entries.firstOrNull { it.descriptor.cameraId == primary.descriptor.cameraId }?.let { entry ->
            val zoomRange = entry.characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            val primaryZoom = if (zoomRange != null) {
                primary.zoomRatio.coerceIn(zoomRange.lower, zoomRange.upper)
            } else {
                null
            }
            attempts.add(CaptureAttempt(entry, primaryZoom))
        }
        if (standard != null) {
            entries.firstOrNull { it.descriptor.cameraId == standard.descriptor.cameraId }?.let { entry ->
                val zoomRange = entry.characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
                // Standard fallback uses the camera's default zoom (no widened ratio).
                val fallbackZoom = if (zoomRange != null &&
                    (entry.descriptor.cameraId != primary.descriptor.cameraId || primary.zoomRatio != 1f)
                ) {
                    if (zoomRange.contains(1f)) 1f else null
                } else {
                    null
                }
                val duplicate = attempts.any {
                    it.entry.descriptor.cameraId == entry.descriptor.cameraId &&
                        it.zoomRatio == fallbackZoom
                }
                if (!duplicate) attempts.add(CaptureAttempt(entry, fallbackZoom))
            }
        }

        for (attempt in attempts) {
            currentCoroutineContext().ensureActive()
            val result = captureSingleFrameInternal(manager, attempt, outputFile)
            if (result != null) return result
        }
        return null
    }

    private fun readCameraEntries(manager: CameraManager): List<CameraEntry> {
        val ids = runCatching { manager.cameraIdList }.getOrNull() ?: return emptyList()
        return ids.mapNotNull { id ->
            val chars = runCatching { manager.getCameraCharacteristics(id) }.getOrNull() ?: return@mapNotNull null
            val facing = chars.get(CameraCharacteristics.LENS_FACING)
            val physicalSize = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
            val focalLengths = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
            val minFocal = focalLengths?.filter { it > 0f }?.minOrNull()
            val activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            val zoomRange = chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            // When supported, use the lowest supported zoom ratio (some wide/ultra-wide
            // front cameras report minimum ratios below 1.0).
            val minZoom = zoomRange?.lower?.takeIf { it.isFinite() && it > 0f } ?: 1f
            CameraEntry(
                descriptor = FrontCameraDescriptor(
                    cameraId = id,
                    isFront = facing == CameraCharacteristics.LENS_FACING_FRONT,
                    sensorWidthMm = physicalSize?.width,
                    sensorHeightMm = physicalSize?.height,
                    minFocalLengthMm = minFocal,
                    activeArrayWidth = activeArray?.width(),
                    activeArrayHeight = activeArray?.height(),
                    minZoomRatio = minZoom
                ),
                characteristics = chars
            )
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun captureSingleFrameInternal(
        manager: CameraManager,
        attempt: CaptureAttempt,
        outputFile: File
    ): String? {
        val cameraId = attempt.entry.descriptor.cameraId
        val characteristics = attempt.entry.characteristics
        val isFront = attempt.entry.descriptor.isFront
        val sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
        val streamMap = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val jpegSize = pickJpegSize(streamMap?.getOutputSizes(ImageFormat.JPEG), attempt.entry.descriptor)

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
                                val afModes = characteristics.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)
                                val afMode = when {
                                    afModes == null || afModes.contains(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE) ->
                                        CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                                    afModes.contains(CaptureRequest.CONTROL_AF_MODE_AUTO) ->
                                        CaptureRequest.CONTROL_AF_MODE_AUTO
                                    else -> CaptureRequest.CONTROL_AF_MODE_OFF
                                }
                                set(CaptureRequest.CONTROL_AF_MODE, afMode)
                                set(CaptureRequest.JPEG_QUALITY, 82.toByte())
                                // Applying CONTROL_ZOOM_RATIO alone leaves SCALER_CROP_REGION at
                                // its full-active-array default, so no extra crop is introduced.
                                attempt.zoomRatio?.let { zoom ->
                                    runCatching { set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom) }
                                }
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
        } catch (e: CancellationException) {
            throw e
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
        var completed = false
        fun finishOnce(dev: CameraDevice?) {
            if (completed) {
                dev?.close()
                return
            }
            completed = true
            if (cont.isActive) {
                cont.resume(dev)
            } else {
                dev?.close()
            }
        }
        try {
            manager.openCamera(
                cameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        // If the capture timed out/cancelled before this callback arrived,
                        // close the late-opened camera instead of leaking it.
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "openCamera failed: ${e.message}")
            finishOnce(null)
        }
    }

    private fun pickJpegSize(sizes: Array<Size>?, descriptor: FrontCameraDescriptor): Size {
        val chosen = FrontCameraOpticsPolicy.selectJpegSize(
            sizes?.map { it.width to it.height }.orEmpty(),
            descriptor.sensorAspectRatio
        )
        return Size(chosen.first, chosen.second)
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
