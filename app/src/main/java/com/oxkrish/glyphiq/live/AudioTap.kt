package com.oxkrish.glyphiq.live

import android.media.audiofx.Visualizer
import android.os.SystemClock
import android.util.Log

/**
 * Reads what the phone is playing, from every app, through Android's Visualizer on the output
 * mix (audio session 0).
 *
 * Why this source:
 * - It needs no screen-capture consent and has no "recording" chip. Apps can't opt out of it,
 *   whereas AudioPlaybackCapture is blocked by apps that set allowAudioPlaybackCapture=false or
 *   use voice/call usages.
 * - The audio framework does the capture and the FFT. We get about 20 small packets per second,
 *   which costs almost nothing.
 * - It delivers no audio we could record: only an 8-bit waveform and FFT snapshot (Android's own
 *   wording: "partial and low quality").
 *
 * What it can't see: audio that never reaches the main mixer. That covers calls, low-latency
 * exclusive (MMAP) streams that some games use, and on some phones hardware-offloaded playback.
 * The service detects a stalled tap and reopens it.
 *
 * Must be opened on the thread whose Looper should receive the captures.
 */
internal class AudioTap(private val onCapture: (fft: ByteArray, waveform: ByteArray, sampleRateHz: Int, rmsMb: Int?) -> Unit) {

    private var visualizer: Visualizer? = null
    private var waveform = ByteArray(0)
    private val measurement = Visualizer.MeasurementPeakRms()
    private var measuring = false

    /** Uptime of the last capture (or of [open]), for the stall watchdog. */
    var lastCaptureMs = 0L
        private set

    val isOpen: Boolean get() = visualizer != null

    /** Returns false (and logs why) when the tap can't be opened; call again later. */
    fun open(): Boolean {
        close()
        val v = try {
            Visualizer(0)
        } catch (e: Exception) {
            // RuntimeException "Cannot initialize Visualizer engine": no permission, audio server busy or restarting.
            Log.w(LiveVisualizer.TAG, "Visualizer unavailable: ${e.javaClass.simpleName}")
            return false
        }
        try {
            v.enabled = false
            v.captureSize = Visualizer.getCaptureSizeRange()[1] // 1024: ~47 Hz per FFT bin at 48 kHz
            v.scalingMode = Visualizer.SCALING_MODE_NORMALIZED
            // NORMALIZED scales every capture to full range, which hides how loud the music is.
            // The RMS measurement gives the real level back (optional: without it, levels stay flat).
            measuring = runCatching { v.measurementMode = Visualizer.MEASUREMENT_MODE_PEAK_RMS }.isSuccess
            val status = v.setDataCaptureListener(listener, Visualizer.getMaxCaptureRate(), true, true)
            check(status == Visualizer.SUCCESS) { "setDataCaptureListener: $status" }
            check(v.setEnabled(true) == Visualizer.SUCCESS) { "setEnabled failed" }
        } catch (e: Exception) {
            Log.w(LiveVisualizer.TAG, "Visualizer setup failed: ${e.javaClass.simpleName} ${e.message}")
            runCatching { v.release() }
            return false
        }
        visualizer = v
        lastCaptureMs = SystemClock.uptimeMillis()
        return true
    }

    fun close() {
        val v = visualizer ?: return
        visualizer = null
        runCatching { v.enabled = false }
        runCatching { v.release() }
    }

    private val listener = object : Visualizer.OnDataCaptureListener {
        override fun onWaveFormDataCapture(v: Visualizer?, data: ByteArray?, samplingRate: Int) {
            if (data == null) return
            if (waveform.size != data.size) waveform = ByteArray(data.size)
            data.copyInto(waveform)
        }

        override fun onFftDataCapture(v: Visualizer?, data: ByteArray?, samplingRate: Int) {
            if (data == null || v !== visualizer) return
            lastCaptureMs = SystemClock.uptimeMillis()
            val rms = if (measuring && runCatching { visualizer!!.getMeasurementPeakRms(measurement) }.getOrNull() == Visualizer.SUCCESS) {
                measurement.mRms.takeIf { it > SILENT_MB }
            } else {
                null
            }
            onCapture(data, waveform, samplingRate / 1000, rms) // the Visualizer reports milliHertz
        }
    }

    private companion object {
        /** The measurement's floor (-96 dB, in millibels): nothing playing. */
        const val SILENT_MB = -9600
    }
}
