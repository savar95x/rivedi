package dev.savar.rivedi

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Hold the mic, say the line, let go (0.94.47, Keep a line). One short utterance through the phone's speech
 * recognizer, straight from the mic: no recording is kept, unlike a voice memo. On the phone when it has the language
 * ([SpeechSupport]), else Google's online recognizer. Create, [start], [stop] and [destroy] on the main thread.
 */
class HoldToSay(
    private val ctx: Context,
    private val lang: String,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    /** Always called once a listen ends; [error] is a short message, or null (nothing heard isn't an error). */
    private val onEnd: (error: String?) -> Unit,
) {
    private var recognizer: SpeechRecognizer? = null
    private var ended = false

    companion object {
        fun available(ctx: Context): Boolean =
            SpeechRecognizer.isRecognitionAvailable(ctx) ||
                (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx))
    }

    fun start(): Boolean {
        if (!SpeechSupport.checked) SpeechSupport.refresh(ctx) // for next time
        val device = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx) && SpeechSupport.onDevice(lang) == true
        val r = runCatching {
            if (device && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
            else if (SpeechRecognizer.isRecognitionAvailable(ctx)) SpeechRecognizer.createSpeechRecognizer(ctx)
            else null
        }.getOrNull() ?: return false
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            if (lang.isNotBlank()) putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            if (device) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            // Holding the mic says when you're done; don't cut a pause in a long line short.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 4000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 4000L)
        }
        r.setRecognitionListener(listener)
        recognizer = r
        ended = false
        return runCatching { r.startListening(intent) }.isSuccess
    }

    /** Let go: the recognizer finishes what it heard and calls back with it. */
    fun stop() { runCatching { recognizer?.stopListening() } }

    fun destroy() {
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private fun end(error: String?) {
        if (ended) return
        ended = true
        onEnd(error)
    }

    private fun best(b: Bundle?): String =
        b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
        override fun onPartialResults(partialResults: Bundle?) { best(partialResults).let { if (it.isNotBlank()) onPartial(it) } }
        override fun onResults(results: Bundle?) {
            best(results).let { if (it.isNotBlank()) onFinal(it) }
            end(null)
        }
        override fun onError(error: Int) {
            end(
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_CLIENT -> null
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> "Couldn't reach the speech service"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Rivedi needs the microphone for this"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "The mic is busy, try again"
                    else -> if (Build.VERSION.SDK_INT >= 31 && (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)) {
                        SpeechSupport.refused(lang)
                        "This language isn't available, try again"
                    } else "Couldn't hear that"
                },
            )
        }
    }
}
