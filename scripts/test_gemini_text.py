"""
Teste em texto do tool calling com a API Gemini, espelhando o GeminiProvider.kt.

Uso:
  Defina a variável de ambiente GEMINI_API_KEY no terminal e rode:
      python tests/test_gemini_text.py
  Para ver o JSON enviado sem chamar a API:
      python tests/test_gemini_text.py --dry-run

Não coloque a chave no código.
"""
import json
import os
import sys
import urllib.error
import urllib.request

MODEL = os.environ.get("GEMINI_MODEL", "gemini-3.5-flash-lite")
URL = f"https://generativelanguage.googleapis.com/v1beta/models/{MODEL}:generateContent"

TOOLS = [
    {
        "name": "tocarMusica",
        "description": "Toca uma música, artista ou playlist no Spotify.",
        "parameters": {
            "type": "OBJECT",
            "properties": {
                "consulta": {"type": "STRING", "description": "Nome da música, artista ou playlist"},
                "artista": {"type": "STRING", "description": "Artista, se mencionado"},
            },
            "required": ["consulta"],
        },
    },
    {
        "name": "controlarReproducao",
        "description": "Pausa, retoma, pula para a próxima ou volta a música atual.",
        "parameters": {
            "type": "OBJECT",
            "properties": {
                "acao": {"type": "STRING", "description": "pausar, retomar, proxima ou anterior"},
            },
            "required": ["acao"],
        },
    },
    {
        "name": "navegarPara",
        "description": "Inicia a rota da posição atual até o destino informado, agora.",
        "parameters": {
            "type": "OBJECT",
            "properties": {
                "destino": {"type": "STRING", "description": "Endereço ou nome do lugar"},
            },
            "required": ["destino"],
        },
    },
]

SYSTEM_TEXT = (
    "Você é o assistente de voz de um carro. Respostas curtas, em português, sem markdown.\n"
    "Use as ferramentas para executar ações. Se faltar informação essencial, pergunte.\n"
    "Contexto: hora 14:30, velocidade 0 km/h, posição -23.5, -46.6."
)


def build_request(history):
    return {
        "systemInstruction": {"parts": [{"text": SYSTEM_TEXT}]},
        "contents": history,
        "tools": [{"functionDeclarations": TOOLS}],
    }


def call_gemini(api_key, body):
    req = urllib.request.Request(
        URL,
        data=json.dumps(body).encode("utf-8"),
        headers={"Content-Type": "application/json", "x-goog-api-key": api_key},
        method="POST",
    )
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        sys.exit(f"Gemini HTTP {e.code}: {e.read().decode('utf-8', 'replace')}")


def parse_parts(data):
    """Retorna (texto, lista de functionCall) como o parseReply do Kotlin."""
    parts = data["candidates"][0]["content"].get("parts", [])
    text = "".join(p.get("text", "") for p in parts)
    calls = [p["functionCall"] for p in parts if "functionCall" in p]
    return text, calls


def fake_execute(name, args):
    """Simula o CarActionExecutor: só imprime, sem integrar com Spotify ou Maps."""
    print(f"   [ação simulada] {name}({args})")
    return {"ok": True}


def run_turn(api_key, history, user_text, dry_run):
    history.append({"role": "user", "parts": [{"text": user_text}]})
    body = build_request(history)

    if dry_run:
        print(json.dumps(body, ensure_ascii=False, indent=2))
        return

    while True:
        data = call_gemini(api_key, body)
        model_content = data["candidates"][0]["content"]
        history.append(model_content)
        text, calls = parse_parts(data)

        if not calls:
            print(f"Assistente: {text.strip() or '(sem resposta)'}")
            return

        # Devolve o resultado de cada ferramenta e pede a resposta final.
        response_parts = []
        for fc in calls:
            result = fake_execute(fc["name"], fc.get("args", {}))
            response_parts.append({"functionResponse": {"name": fc["name"], "response": result}})
        history.append({"role": "user", "parts": response_parts})
        body = build_request(history)


def main():
    dry_run = "--dry-run" in sys.argv
    api_key = os.environ.get("GEMINI_API_KEY", "")
    if not dry_run and not api_key:
        sys.exit("Defina GEMINI_API_KEY antes de rodar (ou use --dry-run).")

    history = []
    frases = [
        "toca alguma coisa do Djavan",
        "me leva até o shopping mais próximo",
        "pausa a música",
        "quanto é dois mais dois",
    ]

    if dry_run:
        run_turn(api_key, history, frases[0], dry_run=True)
        return

    print("Modo texto. Digite uma frase (ou 'sair'). Enter vazio usa os exemplos.")
    while True:
        user = input("Você: ").strip()
        if user.lower() == "sair":
            break
        if not user:
            for f in frases:
                print(f"Você: {f}")
                run_turn(api_key, history, f, dry_run=False)
            break
        run_turn(api_key, history, user, dry_run=False)


if __name__ == "__main__":
    main()
