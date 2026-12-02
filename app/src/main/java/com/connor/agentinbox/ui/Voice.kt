package com.connor.agentinbox.ui

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/** Agent voice recorder for voice replies, the same behaviour as the Notes
 *  app voice overlay recorder (the reference implementation).
 *
 *  Failure is loud and final, the three rules Connor settled after
 *  the fresh-install invalid_media_file bug (2026-12-01):
 *  - The caller checks the RECORD_AUDIO grant BEFORE calling start()
 *    and starts only from the permission grant callback when the
 *    grant was missing (Notes tapIdle). start() is never called in
 *    the same tap that launches the permission request.
 *  - A failed start returns the raw error and never enters the
 *    recording state. There is no placeholder file, ever.
 *  - stop() returns the clip only when it is a non-empty file. An
 *    empty or missing file is deleted and reported as null, and the
 *    caller sends nothing.
 *
 *  On stop the caller uploads the clip to the shared Groq
 *  transcription pipeline behind the Assistant Proxy the dictation route
 *  flow (its HTTP transcribe endpoint, POST
 *  /agent/dictation/transcribe, returns the text that the dictation route
 *  itself delivers onward) and submits the transcript directly as
 *  the item's reply; it never lands in the reply text box.
 *  cancel() discards the audio: nothing is uploaded, nothing sent. */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    var recording: Boolean = false; private set

    /** Start recording. Returns null on success, or the raw error
     *  text on failure, in which case no recording state is entered
     *  and no file is kept. */
    fun start(): String? {
        val f = File(context.cacheDir, "agent_inbox_voice_${System.currentTimeMillis()}.ogg")
        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        try {
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.OGG)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
            rec.setOutputFile(f.absolutePath)
            rec.prepare()
            rec.start()
        } catch (e: Exception) {
            runCatching { rec.release() }
            try { f.delete() } catch (_: Exception) { }
            return "Could not start recording: ${e.message}"
        }
        recorder = rec
        file = f
        recording = true
        return null
    }

    /** Stop recording. Returns the clip when it is a non-empty file;
     *  an empty or missing clip is deleted and null is returned, so
     *  the caller reports an error and uploads nothing. */
    fun stop(): File? {
        val f = file
        try { recorder?.stop() } catch (_: Exception) { }
        try { recorder?.release() } catch (_: Exception) { }
        recorder = null
        file = null
        recording = false
        if (f == null || !f.isFile || f.length() == 0L) {
            if (f != null) try { f.delete() } catch (_: Exception) { }
            return null
        }
        return f
    }

    /** Long-press cancel: stop the recorder and delete the clip. */
    fun cancel() {
        try { recorder?.stop() } catch (_: Exception) { }
        try { recorder?.release() } catch (_: Exception) { }
        recorder = null
        recording = false
        try { file?.delete() } catch (_: Exception) { }
        file = null
    }
}
