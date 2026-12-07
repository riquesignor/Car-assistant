package com.example.carinterface

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.speech.RecognizerIntent
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.launch
import com.example.carinterface.device.WakeWord
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.example.carinterface.data.SettingsStore
import com.example.carinterface.ui.car.CarApp
import com.example.carinterface.ui.car.CarState
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val state = CarState()
    private lateinit var store: SettingsStore
    private lateinit var controller: CarController
    private var tts: TextToSpeech? = null
    private lateinit var wake: WakeWord
    private var preparingWake = false


    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        controller.onResume()
        startWake()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        store = SettingsStore(this)
        state.night = store.getBoolean("night", true)
        state.userName = store.getString("name")

        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) tts?.language = Locale.forLanguageTag("pt-BR")
        }
        tts?.setAudioAttributes(speechAttributes)
        // enquanto a resposta é falada, a palavra de chamada não escuta (para não ouvir a si mesma)
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { runOnUiThread { wake.pause() } }
            override fun onDone(utteranceId: String?) {
                runOnUiThread {
                    releaseFocus()
                    controller.onSpeechDone()
                    // a assistente fez uma pergunta ("Qual o nome desse lugar?"): já abre o microfone
                    if (controller.consumeListenRequest()) listen() else resumeWake()
                }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { runOnUiThread { releaseFocus(); resumeWake() } }
        })

        state.wakeEnabled = store.getBoolean("wake", true)
        wake = WakeWord(this) { runOnUiThread { if (!state.listening) listen() } }

        controller = CarController(this, state, store, lifecycleScope, ::askPermissions)
        controller.onSpeak = ::speak
        controller.onWakeToggle = { on -> if (on) startWake() else { wake.stop(); state.wakeStatus = "Desligada" } }
        controller.start()
        askPermissions()

        setContent { CarApp(state, store, controller, ::listen) }
        handleLink(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    /** Volta do login do Spotify (carinterface://callback?code=...). */
    private fun handleLink(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == "carinterface" && uri.host == "callback") {
            controller.onSpotifyCallback(uri)
            setIntent(Intent(this, MainActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        controller.onResume()
        startWake()
    }

    override fun onPause() {
        // fora da tela, o microfone fica livre para outros apps
        wake.stop()
        super.onPause()
    }

    /** Liga a escuta de "Quinta-feira" (baixa o modelo de voz na primeira vez). */
    private fun startWake() {
        if (!state.wakeEnabled) { state.wakeStatus = "Desligada"; return }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            state.wakeStatus = "Precisa da permissão do microfone"
            return
        }
        if (preparingWake) return
        preparingWake = true
        if (!wake.isModelReady) state.wakeStatus = "Baixando a voz offline…"
        lifecycleScope.launch {
            runCatching {
                wake.prepare { p -> runOnUiThread { state.wakeStatus = "Baixando a voz offline… ${(p * 100).toInt()}%" } }
            }.onSuccess {
                state.wakeReady = true
                state.wakeStatus = "Ouvindo: diga “Quinta-feira”"
                resumeWake()
            }.onFailure {
                state.wakeStatus = "Não deu para baixar a voz offline. Tente de novo com internet."
            }
            preparingWake = false
        }
    }

    private fun resumeWake() {
        if (state.wakeEnabled && state.wakeReady && !state.listening &&
            lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        ) wake.resume()
    }

    private fun askPermissions() {
        permissions.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.READ_CONTACTS,
                Manifest.permission.CALL_PHONE,
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.READ_CALENDAR,
                Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.ANSWER_PHONE_CALLS,
            )
        )
    }

    /* ---------------- ouvir o comando ----------------
     * Reconhecimento dentro do próprio app (sem a tela e sem o apito do Google).
     * Enquanto ouve, a música só abaixa o volume; se o sistema pausar, ela volta sozinha.
     */
    private var recognizer: SpeechRecognizer? = null
    private var musicWasPlaying = false
    private var savedMusicVolume = -1
    private val beepStreams = intArrayOf(AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_SYSTEM)

    private fun listen() {
        if (state.listening) { recognizer?.stopListening(); return }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            state.openVoice()
            state.showToast("Reconhecimento de voz indisponível. Digite o comando.")
            return
        }
        state.openVoice()
        state.listening = true
        tts?.stop()
        // solta o microfone de verdade: com a escuta do "Quinta-feira" aberta, o Google só recebe silêncio
        wake.stop()
        musicWasPlaying = state.playing
        duckMusic(true)
        muteBeep(true)
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also {
            it.setRecognitionListener(recognitionListener)
            recognizer = it
        }
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
        })
    }

    private fun stopListeningUi() {
        state.listening = false
        muteBeep(false)
        duckMusic(false)
        if (musicWasPlaying) controller.resumeMusic()
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            // o apito de início já passou: devolve o som do sistema
            window.decorView.postDelayed({ muteBeep(false) }, 500)
        }
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {
            partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                ?.takeIf { it.isNotBlank() }?.let { state.heard = it }
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}
        override fun onResults(results: Bundle?) {
            stopListeningUi()
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!text.isNullOrBlank()) controller.command(text) else state.closeVoice()
            resumeWake()
        }
        override fun onError(error: Int) {
            stopListeningUi()
            if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                state.heard = null
                state.reply = "Não ouvi nada. Toque no microfone ou diga “Quinta-feira” de novo."
                state.replyStamp++
            } else if (error != SpeechRecognizer.ERROR_CLIENT) {
                state.reply = "O reconhecimento de voz falhou. Verifique a internet."
                state.replyStamp++
            }
            resumeWake()
        }
    }

    private fun duckMusic(on: Boolean) {
        runCatching {
            if (on) {
                val v = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                savedMusicVolume = v
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * 0.35f).toInt().coerceAtLeast(1), 0)
            } else if (savedMusicVolume >= 0) {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, savedMusicVolume, 0)
                savedMusicVolume = -1
            }
        }
    }

    private fun muteBeep(on: Boolean) {
        val dir = if (on) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
        beepStreams.forEach { s -> runCatching { audio.adjustStreamVolume(s, dir, 0) } }
    }

    /* A fala usa o canal de navegação: o Android pausa a música enquanto ela fala e retoma sozinho depois. */
    private val speechAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val audio by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }
    private var focus: AudioFocusRequest? = null

    private fun takeFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = focus ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(speechAttributes)
                .build().also { focus = it }
            audio.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audio.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        }
    }

    private fun releaseFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) focus?.let { audio.abandonAudioFocusRequest(it) }
        else @Suppress("DEPRECATION") audio.abandonAudioFocus(null)
    }

    private fun speak(text: String) {
        if (text.isBlank()) return
        takeFocus()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "reply")
    }

    override fun onDestroy() {
        recognizer?.destroy()
        duckMusic(false)
        muteBeep(false)
        controller.stop()
        wake.release()
        tts?.shutdown()
        super.onDestroy()
    }
}
