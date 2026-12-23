package com.aureus.moneytracking.platform

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * One instance per sheet, on the main thread. The caller owns the permission launcher.
 * On ON_STOP, invalidate any pending permission result and cancel. Close on disposal.
 * Transcripts are suggestions for review, never a request to save.
 */
class AndroidVoiceInput(context: Context) {
    sealed interface Event {
        data object Listening : Event
        data object Processing : Event
        data class Level(val rmsdB: Float) : Event
        data class Transcript(val text: String, val isFinal: Boolean) : Event
        data class Error(val message: String) : Event
    }

    private val context = context.applicationContext
    private var recognizer: SpeechRecognizer? = null
    private var session: Session? = null
    private var closed = false

    /** Call only after a microphone gesture and a current RECORD_AUDIO grant. */
    fun start(onEvent: (Event) -> Unit) {
        checkMainThread()
        if (closed) return
        cancel()
        val current = Session(onEvent, ::release)
        session = current
        val error = try {
            when {
                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                    "Izin mikrofon belum diberikan. Anda tetap dapat mengetik."
                !SpeechRecognizer.isRecognitionAvailable(context) ->
                    "Layanan pengenalan suara tidak tersedia. Anda tetap dapat mengetik."
                else -> {
                    val engine = SpeechRecognizer.createSpeechRecognizer(context)
                    recognizer = engine
                    engine.setRecognitionListener(Listener(current))
                    engine.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
                        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                    })
                    null
                }
            }
        } catch (_: RuntimeException) {
            "Layanan suara tidak dapat dimulai. Anda tetap dapat mengetik."
        }
        if (error != null) current.deliver(Event.Error(error))
    }

    /** End capture once, then wait for a final transcript or error. */
    fun stop() {
        checkMainThread()
        session?.stop { recognizer?.stopListening() }
    }

    fun cancel() {
        checkMainThread()
        session?.cancel()
    }

    fun close() {
        checkMainThread()
        closed = true
        cancel()
    }

    private fun release(cancel: Boolean) {
        session = null
        val engine = recognizer ?: return
        recognizer = null
        if (cancel) {
            try { engine.cancel() } catch (_: RuntimeException) { /* Still destroy the engine. */ }
        }
        try { engine.destroy() } catch (_: RuntimeException) { /* The session is already detached. */ }
    }

    private fun checkMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Pengenalan suara harus dijalankan di thread utama." }
    }

    internal class Session(onEvent: (Event) -> Unit, private val release: (Boolean) -> Unit) {
        private var callback: ((Event) -> Unit)? = onEvent
        private var processing = false

        fun stop(stopListening: () -> Unit) {
            if (callback == null || processing) return
            try {
                stopListening()
            } catch (_: RuntimeException) {
                deliver(Event.Error("Pengenalan suara terhenti. Anda tetap dapat mengetik."))
                return
            }
            deliver(Event.Processing)
        }

        fun deliver(event: Event) {
            val emit = callback ?: return
            when (event) {
                Event.Listening, is Event.Level -> if (processing) return
                Event.Processing -> {
                    if (processing) return
                    processing = true
                }
                is Event.Error -> cancel()
                is Event.Transcript -> if (event.isFinal) finish(cancel = false)
            }
            emit(event)
        }

        fun cancel() = finish(cancel = true)

        private fun finish(cancel: Boolean) {
            if (callback == null) return
            // Some services deliver another callback during cancel or destroy.
            callback = null
            release(cancel)
        }
    }

    private class Listener(private val session: Session) : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = session.deliver(Event.Listening)
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) {
            if (rmsdB.isFinite()) session.deliver(Event.Level(rmsdB))
        }
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = session.deliver(Event.Processing)
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onError(error: Int) {
            val message = when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Izin mikrofon belum diberikan. Anda tetap dapat mengetik."
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Suara belum terbaca. Coba lagi atau isi secara manual."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Layanan suara tidak dapat terhubung. Periksa jaringan atau ketik secara manual."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Layanan suara sedang digunakan. Coba lagi setelah selesai."
                else -> "Pengenalan suara gagal. Anda tetap dapat mengetik."
            }
            session.deliver(Event.Error(message))
        }

        private fun text(results: Bundle?) = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull { it.isNotBlank() }?.trim()

        override fun onResults(results: Bundle?) {
            val text = text(results)
            session.deliver(if (text == null) Event.Error("Suara belum terbaca. Anda tetap dapat mengetik.")
                else Event.Transcript(text, isFinal = true))
        }

        override fun onPartialResults(partialResults: Bundle?) {
            text(partialResults)?.let { session.deliver(Event.Transcript(it, isFinal = false)) }
        }
    }
}
