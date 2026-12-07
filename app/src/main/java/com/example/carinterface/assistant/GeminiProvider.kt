package com.example.carinterface.assistant

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Implementação do LlmProvider com a API Gemini (plano gratuito do Google AI Studio).
 * Endpoint: generateContent com function declarations (tool calling).
 * Ajuste MODEL conforme os modelos disponíveis no seu painel do AI Studio.
 */
class GeminiProvider(
    private val apiKey: String,
    private val model: String = "gemini-3.5-flash-lite"
) : LlmProvider {

    override suspend fun respond(
        history: List<Turn>,
        tools: List<ToolSpec>,
        context: CarContext
    ): LlmReply {
        val body = buildRequest(history, tools, context)
        val json = post(body)
        return parseReply(json)
    }

    private fun buildRequest(history: List<Turn>, tools: List<ToolSpec>, ctx: CarContext): JSONObject {
        val systemText = """
            Seu nome é Quinta-feira. Você é a assistente de voz de um carro, educada e um pouco espirituosa. Responda em português do Brasil, em uma ou duas frases
            curtas, sem markdown, porque a resposta será falada enquanto a pessoa dirige.
            Use as ferramentas para agir. Pedidos compostos viram várias ferramentas na mesma resposta, por exemplo:
            "abre o YouTube e roda o primeiro vídeo" = tocarVideo sem busca; "coloca um vídeo de X" = tocarVideo com busca X;
            "abre as músicas e toca X" = abrirTela musica e tocarMusica X; "salva esse lugar como academia" = salvarLugar academia;
            "me leva na academia" = navegarPara com o nome do lugar salvo.
            Depois de ações (tocar, pausar, pular, abrir tela, ligar, tema) NÃO fale nada: deixe o texto vazio. O motorista vê e ouve o resultado.
            Notícias: chame lerNoticias e conte as 3 mais importantes, uma frase curta cada, sem ler links.
            Se faltar algo essencial, pergunte. Para perguntas sobre clima, rota, agenda, lugares ou música, use a situação abaixo.
            Hora: ${ctx.localTime}. Velocidade: ${ctx.speedKmh?.let { "%.0f km/h".format(it) } ?: "desconhecida"}.
            Posição: ${ctx.latitude ?: "?"}, ${ctx.longitude ?: "?"}.
            ${ctx.extra}
        """.trimIndent()

        val contents = JSONArray()
        history.forEach { turn ->
            val parts = JSONArray()
            when {
                turn.toolResult != null -> parts.put(JSONObject().put(
                    "functionResponse", JSONObject()
                        .put("name", turn.toolResult.name)
                        .put("response", JSONObject(turn.toolResult.result))
                ))
                turn.text != null -> parts.put(JSONObject().put("text", turn.text))
            }
            contents.put(JSONObject()
                .put("role", if (turn.role == Role.USER) "user" else "model")
                .put("parts", parts))
        }

        val declarations = JSONArray()
        tools.forEach { tool ->
            val props = JSONObject()
            tool.parameters.forEach { (name, spec) ->
                props.put(name, JSONObject()
                    .put("type", spec.type.name)
                    .put("description", spec.description))
            }
            val decl = JSONObject()
                .put("name", tool.name)
                .put("description", tool.description)
            // ferramenta sem argumentos vai sem "parameters"
            if (tool.parameters.isNotEmpty()) decl.put("parameters", JSONObject()
                .put("type", "OBJECT")
                .put("properties", props)
                .apply { if (tool.required.isNotEmpty()) put("required", JSONArray(tool.required)) })
            declarations.put(decl)
        }

        return JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemText))))
            .put("contents", contents)
            .put("tools", JSONArray().put(JSONObject().put("functionDeclarations", declarations)))
    }

    private fun parseReply(json: JSONObject): LlmReply {
        val parts = json.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?: return LlmReply(null, emptyList())

        val speech = StringBuilder()
        val calls = mutableListOf<ToolCall>()
        for (i in 0 until parts.length()) {
            val part = parts.getJSONObject(i)
            if (part.has("text")) speech.append(part.getString("text"))
            if (part.has("functionCall")) {
                val fc = part.getJSONObject("functionCall")
                val argsJson = fc.optJSONObject("args") ?: JSONObject()
                val args = argsJson.keys().asSequence().associateWith { argsJson.get(it) }
                calls += ToolCall(fc.getString("name"), args)
            }
        }
        return LlmReply(speech.toString().ifBlank { null }, calls)
    }

    private fun post(body: JSONObject): JSONObject {
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json")
            // Chave no header, não na URL, para não aparecer em logs.
            setRequestProperty("x-goog-api-key", apiKey)
            doOutput = true
            connectTimeout = 10_000
            readTimeout = 30_000
        }
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        val text = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
            .bufferedReader().use { it.readText() }
        if (conn.responseCode !in 200..299) error("Gemini HTTP ${conn.responseCode}: $text")
        return JSONObject(text)
    }
}
