package com.example.carinterface.assistant

/** Catálogo de ferramentas do painel. O LLM só conhece estas; quem executa é o CarController. */
object CarTools {

    val navegarPara = ToolSpec(
        name = "navegarPara",
        description = "Calcula a rota da posição atual até o destino e mostra no mapa. " +
            "Use 'casa', 'trabalho' ou o nome de um lugar salvo pelo motorista exatamente como aparece na lista de lugares salvos.",
        parameters = mapOf("destino" to ParamSpec(ParamType.STRING, "Endereço, nome do lugar, 'casa' ou 'trabalho'")),
        required = listOf("destino"),
    )

    val encerrarRota = ToolSpec(
        name = "encerrarRota",
        description = "Cancela a navegação atual.",
        parameters = emptyMap(),
    )

    val tocarMusica = ToolSpec(
        name = "tocarMusica",
        description = "Procura e toca uma música, artista, álbum ou playlist no Spotify.",
        parameters = mapOf("consulta" to ParamSpec(ParamType.STRING, "O que tocar, por exemplo 'Djavan' ou 'Oceano Djavan'")),
        required = listOf("consulta"),
    )

    val controlarMusica = ToolSpec(
        name = "controlarMusica",
        description = "Controla o que está tocando no celular.",
        parameters = mapOf("acao" to ParamSpec(ParamType.STRING, "Uma destas: pausar, tocar, proxima, anterior")),
        required = listOf("acao"),
    )

    val ligarPara = ToolSpec(
        name = "ligarPara",
        description = "Liga para um contato da agenda do celular.",
        parameters = mapOf("contato" to ParamSpec(ParamType.STRING, "Nome do contato como o motorista falou")),
        required = listOf("contato"),
    )

    val abrirTela = ToolSpec(
        name = "abrirTela",
        description = "Mostra uma tela do painel. Vídeo só abre com o carro parado.",
        parameters = mapOf("tela" to ParamSpec(ParamType.STRING, "Uma destas: inicio, mapa, musica, clima, video, ajustes, tela_cheia (vídeo em tela cheia), sair_tela_cheia")),
        required = listOf("tela"),
    )

    val mudarTema = ToolSpec(
        name = "mudarTema",
        description = "Troca entre o modo dia (claro) e o modo noite (escuro).",
        parameters = mapOf("modo" to ParamSpec(ParamType.STRING, "dia ou noite")),
        required = listOf("modo"),
    )

    val tocarVideo = ToolSpec(
        name = "tocarVideo",
        description = "Abre o YouTube no painel e toca o primeiro vídeo. Com 'busca', procura e toca o primeiro resultado. " +
            "Use para 'abre o YouTube e roda o primeiro vídeo' ou 'coloca um vídeo de receita'.",
        parameters = mapOf("busca" to ParamSpec(ParamType.STRING, "O que procurar; vazio para o primeiro vídeo da página inicial")),
    )

    val lerNoticias = ToolSpec(
        name = "lerNoticias",
        description = "Traz as manchetes mais recentes do g1 com um resumo de cada. Use quando pedirem notícias.",
        parameters = emptyMap(),
    )

    val salvarLugar = ToolSpec(
        name = "salvarLugar",
        description = "Salva a posição atual do carro com um nome, para depois ir até lá dizendo só o nome. " +
            "Se o motorista não disser o nome, chame sem 'nome' que o painel pergunta.",
        parameters = mapOf("nome" to ParamSpec(ParamType.STRING, "Nome do lugar, por exemplo 'academia' ou 'casa da vó'")),
    )

    val todas = listOf(navegarPara, encerrarRota, tocarMusica, controlarMusica, ligarPara, abrirTela, mudarTema, tocarVideo, lerNoticias, salvarLugar)
}
