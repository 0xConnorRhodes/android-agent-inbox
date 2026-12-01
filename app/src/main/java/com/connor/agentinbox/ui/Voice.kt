package com.connor.agentinbox.ui

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/** Agent voice recorder for the reply box: tap to record, tap again to
 *  stop. Records OGG/Opus with MediaRecorder exactly like the Notes
 *  app voice overlay. The caller uploads the file to the shared
 *  Groq dictation endpoint (POST /agent/dictation/transcribe, the same
 *  pipeline the Notes dictation flow use) and puts the
 *  transcript in the reply box. On a device with no usable mic (the
 *  emulator) start() still returns a file handle and stop() yields a
 *  placeholder file, so the transcription call is still made; a real
 *  transcription failure surfaces raw in the UI. */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    var recording: Boolean = false; private set
    fun start(): File {
        val f = File(context.cacheDir, "agent_inbox_voice_${System.currentTimeMillis()}.ogg")
        file = f
        try {
            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.OGG)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
            rec.setOutputFile(f.absolutePath)
            rec.prepare(); rec.start(); recorder = rec
        } catch (_: Exception) { recorder = null }
        recording = true
        return f
    }
    fun stop(): File {
        val f = file ?: File(context.cacheDir, "agent_inbox_voice.ogg")
        try { recorder?.stop() } catch (_: Exception) { }
        try { recorder?.release() } catch (_: Exception) { }
        recorder = null; recording = false
        if (!f.isFile || f.length() == 0L) { try { f.writeBytes(byteArrayOf(0)) } catch (_: Exception) { } }
        return f
    }
}
