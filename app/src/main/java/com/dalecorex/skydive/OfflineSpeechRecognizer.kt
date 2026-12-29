package com.dalecorex.skydive

import android.content.Context
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

class OfflineSpeechRecognizer(context: Context, private val listener: Listener) {
    interface Listener {
        fun onReady()
        fun onTranscript(text: String)
        fun onPartial(text: String)
        fun onError(message: String)
        fun onTimeout()
    }

    private var model: Model? = null
    private var speechService: SpeechService? = null
    val isReady: Boolean get() = model != null
    val isListening: Boolean get() = speechService != null

    init {
        LibVosk.setLogLevel(LogLevel.INFO)
        StorageService.unpack(context, "model-en-us", "model",
            { loaded ->
                model = loaded
                listener.onReady()
            },
            { error -> listener.onError("Failed to unpack offline speech model: ${error.message}") })
    }

    fun start() {
        if (speechService != null) return
        val currentModel = model ?: throw IllegalStateException("Offline speech model is not ready.")
        val recognizer = Recognizer(currentModel, 16000.0f)
        val service = SpeechService(recognizer, 16000.0f)
        speechService = service
        service.startListening(object : RecognitionListener {
            override fun onResult(hypothesis: String?) {
                if (!hypothesis.isNullOrEmpty()) listener.onTranscript(hypothesis)
            }

            override fun onFinalResult(hypothesis: String?) {
                if (!hypothesis.isNullOrEmpty()) listener.onTranscript(hypothesis)
                stop()
            }

            override fun onPartialResult(hypothesis: String?) {
                if (!hypothesis.isNullOrEmpty()) listener.onPartial(hypothesis)
            }

            override fun onError(e: Exception?) {
                speechService = null
                listener.onError(e?.message ?: "Offline speech recognition failed.")
            }

            override fun onTimeout() {
                speechService = null
                listener.onTimeout()
            }
        })
    }

    fun stop() {
        speechService?.stop()
        speechService = null
    }

    fun shutdown() {
        speechService?.stop()
        speechService?.shutdown()
        speechService = null
    }
}
