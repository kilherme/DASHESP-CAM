package com.example.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.data.model.EspCamConnectionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit

data class EspCamTestResult(
    val success: Boolean,
    val message: String,
    val latencyMs: Long = 0L
)

/**
 * Real OkHttp MJPEG stream client compatible with ESP32-CAM firmware
 * (CameraWebServer /stream or any HTTP multipart/x-mixed-replace JPEG feed).
 */
class EspCamStreamClient {

    private val streamClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val testClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

    suspend fun testConnection(rawUrl: String): EspCamTestResult = withContext(Dispatchers.IO) {
        val url = normalizeUrl(rawUrl)
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return@withContext EspCamTestResult(false, "URL inválida. Use http://IP:PORTA/stream")
        }
        val start = System.currentTimeMillis()
        try {
            val request = Request.Builder().url(url).get().build()
            testClient.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - start
                if (response.isSuccessful) {
                    val contentType = response.header("Content-Type").orEmpty()
                    val detail = if (contentType.contains("multipart", ignoreCase = true) ||
                        contentType.contains("image", ignoreCase = true)
                    ) {
                        "Stream ativo ($latency ms)"
                    } else {
                        "HTTP ${response.code} ($latency ms)"
                    }
                    EspCamTestResult(true, detail, latency)
                } else {
                    EspCamTestResult(false, "Resposta HTTP ${response.code}", latency)
                }
            }
        } catch (e: Exception) {
            val message = e.localizedMessage?.take(80) ?: "Sem resposta da ESP32-CAM"
            EspCamTestResult(false, message)
        }
    }

    suspend fun streamFrames(
        rawUrl: String,
        onStateChange: (EspCamConnectionState, String?) -> Unit,
        onFpsUpdate: (Int) -> Unit,
        onFrame: (Bitmap) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val url = normalizeUrl(rawUrl)
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            onStateChange(EspCamConnectionState.ERROR, "URL inválida")
            return@withContext
        }

        onStateChange(EspCamConnectionState.CONNECTING, null)

        val request = Request.Builder()
            .url(url)
            .header("Connection", "keep-alive")
            .build()

        val call = streamClient.newCall(request)
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    onStateChange(EspCamConnectionState.ERROR, "HTTP ${response.code}")
                    return@withContext
                }
                val body = response.body ?: run {
                    onStateChange(EspCamConnectionState.ERROR, "Stream vazio")
                    return@withContext
                }

                onStateChange(EspCamConnectionState.CONNECTED, null)
                readJpegFrames(body.byteStream(), onFpsUpdate, onFrame)
            }
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        } catch (e: Exception) {
            if (currentCoroutineContext().isActive) {
                onStateChange(
                    EspCamConnectionState.ERROR,
                    e.localizedMessage?.take(72) ?: "Conexão perdida"
                )
            }
        }
    }

    /**
     * Scans the incoming byte stream for JPEG SOI (0xFF 0xD8) and EOI (0xFF 0xD9) markers.
     * Works with both standard ESP32-CAM multipart/x-mixed-replace and raw concatenated MJPEG.
     */
    private suspend fun readJpegFrames(
        input: InputStream,
        onFpsUpdate: (Int) -> Unit,
        onFrame: (Bitmap) -> Unit,
    ) {
        val buffer = ByteArray(16 * 1024)
        val frameOut = ByteArrayOutputStream(64 * 1024)
        var inFrame = false
        var prevByte = -1
        var framesInWindow = 0
        var windowStart = System.currentTimeMillis()

        while (currentCoroutineContext().isActive) {
            val bytesRead = input.read(buffer)
            if (bytesRead <= 0) break

            for (i in 0 until bytesRead) {
                val b = buffer[i].toInt() and 0xFF
                if (!inFrame) {
                    if (prevByte == 0xFF && b == 0xD8) {
                        inFrame = true
                        frameOut.reset()
                        frameOut.write(0xFF)
                        frameOut.write(0xD8)
                    }
                } else {
                    frameOut.write(b)
                    if (frameOut.size() > MAX_FRAME_BYTES) {
                        inFrame = false
                        frameOut.reset()
                    } else if (prevByte == 0xFF && b == 0xD9) {
                        inFrame = false
                        val jpegBytes = frameOut.toByteArray()
                        frameOut.reset()
                        val bitmap = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
                        if (bitmap != null) {
                            onFrame(bitmap)
                            framesInWindow++
                            val now = System.currentTimeMillis()
                            if (now - windowStart >= 1000L) {
                                val fps = (framesInWindow * 1000f / (now - windowStart)).toInt()
                                onFpsUpdate(fps)
                                framesInWindow = 0
                                windowStart = now
                            }
                        }
                    }
                }
                prevByte = b
            }
        }
    }

    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.isNotEmpty() && !trimmed.contains("://")) {
            "http://$trimmed"
        } else {
            trimmed
        }
    }

    companion object {
        private const val MAX_FRAME_BYTES = 2 * 1024 * 1024 // 2 MB safety cap per frame
    }
}
