package com.example.carinterface

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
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

    private val speech = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        state.listening = false
        val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == RESULT_OK && !text.isNullOrBlank()) controller.command(text)
    }

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        controller.onResume()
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

        controller = CarController(this, state, store, lifecycleScope, ::askPermissions)
        controller.onSpeak = ::speak
        controller.start()
        askPermissions()

        setContent { CarApp(state, store, controller, ::listen) }
    }

    override fun onResume() {
        super.onResume()
        controller.onResume()
    }

    private fun askPermissions() {
        permissions.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.READ_CONTACTS,
                Manifest.permission.CALL_PHONE,
            )
        )
    }

    private fun listen() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Fale um comando")
        }
        try {
            state.openVoice()
            state.listening = true
            tts?.stop()
            speech.launch(intent)
        } catch (_: ActivityNotFoundException) {
            state.listening = false
            state.showToast("Reconhecimento de voz indisponível. Digite o comando.")
        }
    }

    private fun speak(text: String) {
        if (text.isNotBlank()) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "reply")
    }

    override fun onDestroy() {
        controller.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
