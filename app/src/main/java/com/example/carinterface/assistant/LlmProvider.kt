package com.example.carinterface.assistant

/** Uma ação que o LLM pode pedir ao app. */
data class ToolCall(val name: String, val args: Map<String, Any?>)

/** Resposta do LLM: texto para falar e/ou ações a executar. */
data class LlmReply(val speech: String?, val toolCalls: List<ToolCall>)

/**
 * Abstração do provedor de IA. Trocar Gemini por NVIDIA é só criar outra implementação.
 * Chamadas de rede devem rodar fora da thread principal (ex.: Dispatchers.IO).
 */
interface LlmProvider {
    suspend fun respond(
        history: List<Turn>,
        tools: List<ToolSpec>,
        context: CarContext
    ): LlmReply
}

data class Turn(val role: Role, val text: String? = null, val toolResult: ToolResult? = null)
enum class Role { USER, MODEL }
data class ToolResult(val name: String, val result: Map<String, Any?>)

/** Descrição de uma ferramenta, enviada ao LLM. */
data class ToolSpec(
    val name: String,
    val description: String,
    val parameters: Map<String, ParamSpec>,
    val required: List<String> = emptyList()
)

data class ParamSpec(val type: ParamType, val description: String)
enum class ParamType { STRING, NUMBER, BOOLEAN }

/** Contexto enviado junto a cada pedido para o LLM resolver referências como "aqui" ou "perto de mim". */
data class CarContext(
    val latitude: Double?,
    val longitude: Double?,
    val speedKmh: Double?,
    val localTime: String,
    /** Situação do painel (clima, rota, música...) para o modelo responder perguntas. */
    val extra: String = "",
)
