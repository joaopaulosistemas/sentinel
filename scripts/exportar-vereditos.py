#!/usr/bin/env python3
"""Exporta o resumo dos vereditos humanos (Mesa de decisão) para docs/evolucao/vereditos-humanos.json.

Os vereditos ficam no banco da API (PUT /api/v1/reviews/verdicts, gravados pela aba "Revisão por amostragem").
O ciclo não tem o banco; este script traz o resumo por regra para um arquivo que se comita e o ciclo lê, no mesmo
espaço de `decisoes-humanas.json`. Só lê da API; o arquivo é o único destino.

Uso: SENTINEL_URL=http://localhost:8080 SENTINEL_API_KEY=... exportar-vereditos.py          (grava o arquivo)
     exportar-vereditos.py --de-arquivo resumo.json [--saida destino.json]               (usa um resumo já baixado)
     exportar-vereditos.py --check [arquivo]                                              (só valida o arquivo gravado)

Uma regra entra em `revisar` quando já tem pelo menos MINIMO_CONFERIDOS vereditos (sem contar dúvida) e a taxa de
não procede chega a LIMITE_FP: é o sinal para o ciclo olhar a regra antes de gastar volta em outra coisa.
"""
import json, os, pathlib, sys, urllib.error, urllib.request

RAIZ = pathlib.Path(__file__).resolve().parent.parent
PADRAO = RAIZ / "docs" / "evolucao" / "vereditos-humanos.json"
MINIMO_CONFERIDOS = 5
LIMITE_FP = 0.5
CAMPOS = ("ruleId", "total", "truePositive", "falsePositive", "unsure")


def montar(resumo):
    """Do resumo da API ao conteúdo do arquivo: contagens por regra e a lista `revisar`. Sem data: mesmas entradas, mesmos bytes."""
    if not isinstance(resumo, list):
        raise ValueError("o resumo da API precisa ser uma lista")
    regras = []
    for i, r in enumerate(resumo):
        if not isinstance(r, dict) or any(c not in r for c in CAMPOS):
            raise ValueError(f"resumo[{i}]: faltam campos ({', '.join(CAMPOS)})")
        conferidos = r["truePositive"] + r["falsePositive"]
        taxa = r["falsePositive"] / conferidos if conferidos else None
        regras.append({
            "ruleId": r["ruleId"], "total": r["total"], "procede": r["truePositive"], "naoProcede": r["falsePositive"],
            "duvida": r["unsure"], "taxaNaoProcede": None if taxa is None else round(taxa, 4),
        })
    regras.sort(key=lambda x: (-(x["taxaNaoProcede"] if x["taxaNaoProcede"] is not None else -1), x["ruleId"]))
    revisar = [x["ruleId"] for x in regras
               if x["taxaNaoProcede"] is not None and x["procede"] + x["naoProcede"] >= MINIMO_CONFERIDOS and x["taxaNaoProcede"] >= LIMITE_FP]
    return {"versao": 1, "regras": regras, "revisar": revisar}


def validar(dados):
    if not isinstance(dados, dict):
        return ["a raiz do arquivo precisa ser um objeto"]
    problemas = []
    if dados.get("versao") != 1:
        problemas.append("versao deve ser 1")
    regras = dados.get("regras")
    if not isinstance(regras, list):
        return problemas + ["regras deve ser uma lista"]
    ids = [r.get("ruleId") if isinstance(r, dict) else None for r in regras]
    for i, r in enumerate(regras):
        if not isinstance(r, dict) or not isinstance(r.get("ruleId"), str) or not r["ruleId"]:
            problemas.append(f"regras[{i}]: ruleId ausente")
    if len(set(ids)) != len(ids):
        problemas.append("ruleId repetido em regras")
    revisar = dados.get("revisar")
    if not isinstance(revisar, list) or any(x not in ids for x in revisar):
        problemas.append("revisar deve listar só regras presentes em regras")
    return problemas


def baixar(url, chave):
    req = urllib.request.Request(url.rstrip("/") + "/api/v1/reviews/verdicts/summary", headers={"Accept": "application/json"})
    if chave:
        req.add_header("X-API-Key", chave)
    try:
        with urllib.request.urlopen(req, timeout=20) as resp:
            return json.load(resp)
    except urllib.error.HTTPError as e:
        dica = " (informe SENTINEL_API_KEY)" if e.code in (401, 403) else ""
        raise SystemExit(f"a API respondeu {e.code} em {req.full_url}{dica}")
    except (urllib.error.URLError, TimeoutError) as e:
        raise SystemExit(f"não consegui falar com {req.full_url}: {e}. Defina SENTINEL_URL com o endereço da API em execução.")


def texto(conteudo):
    return json.dumps(conteudo, ensure_ascii=False, indent=2) + "\n"


def main(argv):
    if "--check" in argv:
        args = [a for a in argv if a != "--check"]
        caminho = pathlib.Path(args[0]) if args else PADRAO
        try:
            dados = json.loads(caminho.read_text(encoding="utf-8"))
        except FileNotFoundError:
            print(f"arquivo não encontrado: {caminho}", file=sys.stderr)
            return 1
        except json.JSONDecodeError as e:
            print(f"{caminho}: JSON inválido ({e})", file=sys.stderr)
            return 1
        problemas = validar(dados)
        for p in problemas:
            print(f"  - {p}", file=sys.stderr)
        if problemas:
            return 1
        print(f"vereditos humanos em dia ({len(dados['regras'])} regras, {len(dados['revisar'])} para revisar)")
        return 0
    saida = pathlib.Path(argv[argv.index("--saida") + 1]) if "--saida" in argv else PADRAO
    if "--de-arquivo" in argv:
        resumo = json.loads(pathlib.Path(argv[argv.index("--de-arquivo") + 1]).read_text(encoding="utf-8"))
    else:
        resumo = baixar(os.environ.get("SENTINEL_URL", "http://localhost:8080"), os.environ.get("SENTINEL_API_KEY"))
    try:
        conteudo = montar(resumo)
    except ValueError as e:
        print(f"resumo inválido: {e}", file=sys.stderr)
        return 1
    saida.write_text(texto(conteudo), encoding="utf-8")
    print(f"{len(conteudo['regras'])} regras gravadas em {saida}; para revisar: {', '.join(conteudo['revisar']) or 'nenhuma'}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
