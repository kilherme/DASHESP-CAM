package com.example.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import android.view.Surface
import java.io.File

/**
 * Encodes live Bitmap frames (e.g. from ESP32-CAM Wi-Fi MJPEG stream) into a standard H.264 MP4
 * file using MediaCodec's input Surface + MediaMuxer for universal device compatibility.
 */
class Mp4FrameEncoder(
    val outputFile: File,
    rawWidth: Int,
    rawHeight: Int,
    private val fps: Int = 15,
    private val bitRate: Int = 1_500_000,
) {
    private val width: Int = (rawWidth / 16).coerceAtLeast(1) * 16
    private val height: Int = (rawHeight / 16).coerceAtLeast(1) * 16

    private var encoder: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var muxer: MediaMuxer? = null
    private var trackIndex = -1
    private var muxerStarted = false
    private var frameCount = 0
    private var lastPtsUs = -1L
    private var closed = false
    private val bufferInfo = MediaCodec.BufferInfo()
    private val destRect = Rect(0, 0, width, height)

    @Volatile
    var isStarted: Boolean = false
        private set

    fun start(): Boolean {
        return try {
            outputFile.parentFile?.mkdirs()
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                )
                setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = codec.createInputSurface()
            codec.start()

            val mediaMuxer = MediaMuxer(
                outputFile.absolutePath,
                MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            )

            encoder = codec
            inputSurface = surface
            muxer = mediaMuxer
            isStarted = true
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start MP4 encoder for ${outputFile.name}", e)
            abort()
            false
        }
    }

    fun encodeFrame(bitmap: Bitmap) {
        if (!isStarted || closed) return
        val surface = inputSurface ?: return
        var canvas: Canvas? = null
        try {
            canvas = surface.lockCanvas(null)
            canvas.drawColor(Color.BLACK)
            val srcRatio = bitmap.width.toFloat() / bitmap.height.toFloat().coerceAtLeast(1f)
            val dstRatio = width.toFloat() / height.toFloat().coerceAtLeast(1f)
            if (srcRatio > dstRatio) {
                val scaledH = (width / srcRatio).toInt()
                val top = (height - scaledH) / 2
                destRect.set(0, top, width, top + scaledH)
            } else {
                val scaledW = (height * srcRatio).toInt()
                val left = (width - scaledW) / 2
                destRect.set(left, 0, left + scaledW, height)
            }
            canvas.drawBitmap(bitmap, null, destRect, null)
            frameCount++
        } catch (e: Exception) {
            Log.w(TAG, "Canvas frame draw error", e)
        } finally {
            if (canvas != null) {
                try {
                    surface.unlockCanvasAndPost(canvas)
                } catch (e: Exception) {
                    Log.w(TAG, "unlockCanvasAndPost failed", e)
                }
            }
        }
        drainEncoder(endOfStream = false)
    }

    fun finish(): Boolean {
        if (closed) return outputFile.exists() && outputFile.length() > 0L
        closed = true
        isStarted = false
        return try {
            encoder?.signalEndOfInputStream()
            drainEncoder(endOfStream = true)
            releaseResources()
            val ok = frameCount > 0 && muxerStarted && outputFile.exists() && outputFile.length() > 0L
            if (!ok && outputFile.exists()) {
                outputFile.delete()
            }
            ok
        } catch (e: Exception) {
            Log.e(TAG, "Failed to finalize MP4 ${outputFile.name}", e)
            releaseResources()
            if (outputFile.exists()) outputFile.delete()
            false
        }
    }

    fun abort() {
        if (closed) return
        closed = true
        isStarted = false
        releaseResources()
        try {
            if (outputFile.exists()) outputFile.delete()
        } catch (_: Exception) {
        }
    }

    private fun drainEncoder(endOfStream: Boolean) {
        val codec = encoder ?: return
        val mediaMuxer = muxer ?: return
        var attempts = 0
        while (attempts < MAX_DRAIN_LOOPS) {
            attempts++
            val outputStatus = codec.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
            when {
                outputStatus == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }

                outputStatus == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = mediaMuxer.addTrack(codec.outputFormat)
                        mediaMuxer.start()
                        muxerStarted = true
                    }
                }

                outputStatus >= 0 -> {
                    val encodedData = codec.getOutputBuffer(outputStatus)
                    if (encodedData != null) {
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                            bufferInfo.size = 0
                        }
                        if (bufferInfo.size > 0 && muxerStarted) {
                            encodedData.position(bufferInfo.offset)
                            encodedData.limit(bufferInfo.offset + bufferInfo.size)
                            if (bufferInfo.presentationTimeUs <= lastPtsUs) {
                                bufferInfo.presentationTimeUs = lastPtsUs + (1_000_000L / fps)
                            }
                            lastPtsUs = bufferInfo.presentationTimeUs
                            mediaMuxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                        }
                    }
                    codec.releaseOutputBuffer(outputStatus, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
    }

    private fun releaseResources() {
        try {
            inputSurface?.release()
        } catch (_: Exception) {
        }
        inputSurface = null

        try {
            encoder?.stop()
        } catch (_: Exception) {
        }
        try {
            encoder?.release()
        } catch (_: Exception) {
        }
        encoder = null

        try {
            if (muxerStarted) {
                muxer?.stop()
            }
        } catch (_: Exception) {
        }
        try {
            muxer?.release()
        } catch (_: Exception) {
        }
        muxer = null
        muxerStarted = false
    }

    companion object {
        private const val TAG = "Mp4FrameEncoder"
        private const val MAX_DRAIN_LOOPS = 80
    }
}
