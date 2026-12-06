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

class AndroidVoiceInput(context: Context) {
    sealed interface Event {
        data object Listening : Event
        data object Processing : Event
        data class Transcript(val text: String, val isFinal: Boolean) : Event
        data class Error(val message: String) : Event
    }

    private val context = context.applicationContext
    private var recognizer: SpeechRecognizer? = null
    private var generation = 0L
    private var closed = false
    private var callback: ((Event) -> Unit)? = null

    fun start(onEvent: (Event) -> Unit) {
        checkMainThread()
        check(!closed) { "Pengenalan suara sudah ditutup." }
        cancel()
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            onEvent(Event.Error("Izinkan mikrofon melalui tombol suara, atau isi secara manual."))
            return
        }
        callback = onEvent
        val session = generation
        fun emit(event: Event) {
            if (!closed && generation == session) onEvent(event)
        }
        fun finish(event: Event) {
            if (closed || generation != session) return
            val previous = recognizer
            recognizer = null
            generation++
            callback = null
            try { previous?.destroy() } catch (_: RuntimeException) { /* The session is already invalidated. */ }
            onEvent(event)
        }
        try {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                finish(Event.Error("Layanan pengenalan suara tidak tersedia. Anda tetap dapat mengetik."))
                return
            }
            val engine = SpeechRecognizer.createSpeechRecognizer(context)
            recognizer = engine
            engine.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = emit(Event.Listening)
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = emit(Event.Processing)
                override fun onError(error: Int) {
                    val message = when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Izin mikrofon belum diberikan. Anda tetap dapat mengetik."
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Suara belum terbaca. Coba lagi atau isi secara manual."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Layanan suara tidak dapat terhubung. Periksa jaringan atau ketik secara manual."
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Layanan suara sedang digunakan. Coba lagi setelah selesai."
                        else -> "Pengenalan suara gagal. Isian Anda tetap dapat diperbaiki secara manual."
                    }
                    finish(Event.Error(message))
                }
                override fun onResults(results: Bundle?) {
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull { it.isNotBlank() }
                    finish(if (text == null) Event.Error("Suara belum terbaca. Anda tetap dapat mengetik.") else Event.Transcript(text, true))
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull { it.isNotBlank() }?.let { emit(Event.Transcript(it, false)) }
                }
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            engine.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            })
        } catch (_: RuntimeException) {
            finish(Event.Error("Layanan suara tidak dapat dimulai. Anda tetap dapat mengetik."))
        }
    }

    fun stop() {
        checkMainThread()
        try {
            recognizer?.stopListening()
        } catch (_: RuntimeException) {
            val previous = callback
            cancel()
            previous?.invoke(Event.Error("Pengenalan suara terhenti. Anda tetap dapat mengetik."))
        }
    }

    fun cancel() {
        checkMainThread()
        generation++
        val previous = recognizer
        recognizer = null
        callback = null
        try { previous?.cancel() } catch (_: RuntimeException) { /* Late callbacks are invalidated. */ }
        try { previous?.destroy() } catch (_: RuntimeException) { /* No recognizer is retained. */ }
    }

    fun close() {
        checkMainThread()
        closed = true
        cancel()
    }

    private fun checkMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Pengenalan suara harus dijalankan di thread utama." }
    }
}
