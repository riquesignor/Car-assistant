package com.example.carinterface.device

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Fica ouvindo só a palavra de chamada ("Quinta-feira"), direto no celular, sem internet.
 * Usa o Vosk (open source) com uma gramática fechada: ele só reconhece a frase de chamada
 * ou "[unk]" (qualquer outra coisa), o que gasta pouco processador e evita alarmes falsos.
 *
 * O modelo em português (~32 MB) é baixado uma vez, na primeira ativação.
 */
class WakeWord(private val context: Context, private val onWake: () -> Unit) {

    companion object {
        const val PHRASE = "quinta feira"
        private const val MODEL_NAME = "vosk-model-small-pt-0.3"
        private const val MODEL_URL = "https://alphacephei.com/vosk/models/$MODEL_NAME.zip"
        private const val SAMPLE_RATE = 16000f
    }

    private var model: Model? = null
    private var service: SpeechService? = null
    private var recognizer: Recognizer? = null
    private var lastWake = 0L

    private val modelDir: File get() = File(context.filesDir, "vosk/$MODEL_NAME")

    // o modelo pequeno em português vem com os arquivos soltos; os maiores usam a pasta am/
    val isModelReady: Boolean get() = File(modelDir, "final.mdl").exists() || File(modelDir, "am/final.mdl").exists()

    /** Baixa e descompacta o modelo, se ainda não estiver no aparelho. progress vai de 0 a 1. */
    suspend fun prepare(progress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        if (!isModelReady) download(progress)
        if (model == null) model = Model(modelDir.absolutePath)
    }

    private fun download(progress: (Float) -> Unit) {
        val root = File(context.filesDir, "vosk").apply { mkdirs() }
        val tmp = File(root, "model.zip")
        val conn = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
        }
        try {
            if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode} ao baixar o modelo de voz")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: 32_000_000L
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        progress((done.toFloat() / total).coerceAtMost(0.99f))
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        // descompacta dentro de filesDir/vosk, sem deixar caminhos saírem da pasta
        val canonicalRoot = root.canonicalPath + File.separator
        ZipInputStream(tmp.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val out = File(root, entry.name)
                if (!out.canonicalPath.startsWith(canonicalRoot)) error("Arquivo inválido no modelo")
                if (entry.isDirectory) out.mkdirs() else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zip.copyTo(it) }
                }
            }
        }
        tmp.delete()
        progress(1f)
    }

    /** Começa a ouvir. Precisa da permissão de microfone e do modelo pronto. */
    fun start() {
        val m = model ?: return
        if (service != null) { service?.setPause(false); return }
        val rec = Recognizer(m, SAMPLE_RATE, "[\"$PHRASE\", \"[unk]\"]")
        recognizer = rec
        service = SpeechService(rec, SAMPLE_RATE).also { it.startListening(listener) }
    }

    /** Solta o microfone (por exemplo, enquanto o reconhecedor do Google está ouvindo o comando). */
    fun pause() {
        // não chamar recognizer.reset() aqui: o Vosk está decodificando em outra thread e isso derruba o app
        service?.setPause(true)
    }

    fun resume() { if (service == null) start() else service?.setPause(false) }

    fun stop() {
        service?.stop()
        service?.shutdown()
        service = null
        recognizer?.close()
        recognizer = null
    }

    fun release() {
        stop()
        model?.close()
        model = null
    }

    private fun heard(json: String?, key: String) {
        val text = runCatching { JSONObject(json ?: return).optString(key) }.getOrNull() ?: return
        if (!text.contains(PHRASE)) return
        val now = System.currentTimeMillis()
        if (now - lastWake < 3_000) return
        lastWake = now
        onWake()
    }

    private val listener = object : RecognitionListener {
        override fun onPartialResult(hypothesis: String?) = heard(hypothesis, "partial")
        override fun onResult(hypothesis: String?) = heard(hypothesis, "text")
        override fun onFinalResult(hypothesis: String?) = heard(hypothesis, "text")
        override fun onError(exception: Exception?) { stop() }
        override fun onTimeout() {}
    }
}
