package com.example.carinterface.assistant

/** Catálogo de ferramentas do modo painel (MVP). O LLM só conhece estas. */
object CarTools {

    val tocarMusica = ToolSpec(
        name = "tocarMusica",
        description = "Toca uma música, artista ou playlist no Spotify.",
        parameters = mapOf(
            "consulta" to ParamSpec(ParamType.STRING, "Nome da música, artista ou playlist"),
            "artista" to ParamSpec(ParamType.STRING, "Artista, se mencionado")
        ),
        required = listOf("consulta")
    )

    val controlarReproducao = ToolSpec(
        name = "controlarReproducao",
        description = "Pausa, retoma, pula para a próxima ou volta a música atual.",
        parameters = mapOf(
            "acao" to ParamSpec(ParamType.STRING, "pausar, retomar, proxima ou anterior")
        ),
        required = listOf("acao")
    )

    val navegarPara = ToolSpec(
        name = "navegarPara",
        description = "Inicia a rota da posição atual até o destino informado, agora.",
        parameters = mapOf(
            "destino" to ParamSpec(ParamType.STRING, "Endereço ou nome do lugar")
        ),
        required = listOf("destino")
    )

    val todas = listOf(tocarMusica, controlarReproducao, navegarPara)
}

/**
 * Executa as ações pedidas pelo LLM. Valida argumentos antes de agir.
 * Retorna um mapa que volta ao LLM como ToolResult.
 */
class CarActionExecutor(
    private val spotify: SpotifyController,
    private val maps: MapsLauncher
) {
    suspend fun execute(call: ToolCall): Map<String, Any?> = when (call.name) {
        "tocarMusica" -> {
            val consulta = call.args["consulta"] as? String
                ?: return mapOf("erro" to "consulta ausente")
            spotify.play(consulta, call.args["artista"] as? String)
            mapOf("ok" to true)
        }
        "controlarReproducao" -> {
            val acao = call.args["acao"] as? String
                ?: return mapOf("erro" to "acao ausente")
            spotify.control(acao)
            mapOf("ok" to true)
        }
        "navegarPara" -> {
            val destino = call.args["destino"] as? String
                ?: return mapOf("erro" to "destino ausente")
            maps.startNavigation(destino)
            mapOf("ok" to true)
        }
        else -> mapOf("erro" to "ferramenta desconhecida: ${call.name}")
    }
}

/** Interfaces das integrações. Implementações reais ficam em outros arquivos. */
interface SpotifyController {
    suspend fun play(query: String, artist: String?)
    suspend fun control(action: String)
}

interface MapsLauncher {
    fun startNavigation(destination: String)
}
