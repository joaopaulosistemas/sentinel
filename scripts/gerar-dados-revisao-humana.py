#!/usr/bin/env python3
"""Gera os dados da tela "Revisão humana" do painel (PROTÓTIPO) a partir dos .md/.json de docs/evolucao.

Saída: audit-dashboard/src/pages/RevisaoHumana/dados.gerados.json
  amostra: linhas de docs/evolucao/revisao-humana.md (a mesma leitura de concordancia-revisao.py)
  pendencias: lista bruta de docs/evolucao/estado.json
  codigoReal: quantos repositórios aguardam aprovação em audit-rules/calibracao/codigo-real.json
  enxame: propostas no stage e melhorias do clone de joaopaulosistemas/sentinel-enxame (estado/estado.json); lido só, nunca escrito
Uso: python3 scripts/gerar-dados-revisao-humana.py [pasta-do-sentinel-enxame]  (padrão: ../sentinel-enxame ou ENXAME_DIR)
"""
import json, os, re, sys

RAIZ = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from importlib.machinery import SourceFileLoader  # noqa: E402

conc = SourceFileLoader("concordancia", os.path.join(RAIZ, "scripts", "concordancia-revisao.py")).load_module()
LINK = re.compile(r"\[([^\]]+)\]\(([^)]+)\)")


def titulo_curto(t, limite=110):
    """Primeira parte do título da lacuna (antes do primeiro ':'), cortada em palavra."""
    t = t.split(": ")[0] if len(t.split(": ")[0]) >= 25 else t
    if len(t) <= limite:
        return t
    return t[:limite].rsplit(" ", 1)[0] + "…"


def ler_enxame(pasta):
    caminho = os.path.join(pasta, "estado", "estado.json")
    if not os.path.exists(caminho):
        return None
    e = json.load(open(caminho, encoding="utf-8"))
    stage = [{
        "id": x["lacuna"], "titulo": titulo_curto(x["titulo"]), "area": x["area"], "onda": x["onda"], "entrouEm": x["entrou_em"],
        "testes": x.get("testes", ""), "semNumero": len(x.get("pendencias", [])), "naoVerificado": bool(x.get("nao_verificado")),
        "conflitos": x.get("conflitos", []), "segundaLeitura": x.get("segunda_leitura", ""),
    } for x in e.get("stage", [])]
    melhorias = [{"id": m["id"], "titulo": m["titulo"], "evidencia": m["evidencia"]} for m in e.get("melhorias", {}).get("propostas", [])]
    return {"geradoEm": e["atualizado_em"], "onda": e["onda"], "stage": stage, "melhorias": melhorias}


def repos_proibidos(conjuntos):
    """Repositórios cujo código a Mesa nunca mostra: validação, reservado e os de benchmark fixos desses grupos (spec 003)."""
    proibidos = set()
    for grupo in ("validacao", "reservado"):
        proibidos.update(r.lower() for r in conjuntos.get(grupo, {}).get("repositorios_fixos", []))
    return proibidos


def conferir_separacao(linhas, conjuntos):
    """Repositórios da amostra que pertencem a validação ou reservado (lista vazia quando está tudo certo)."""
    proibidos = repos_proibidos(conjuntos)
    return sorted({l["repo"] for l in linhas if l["repo"].lower() in proibidos})


def main():
    pasta_enxame = sys.argv[1] if len(sys.argv) > 1 else os.environ.get("ENXAME_DIR", os.path.join(RAIZ, "..", "sentinel-enxame"))
    linhas = []
    for i, (rodada, repo, regra, local, ag, hu) in enumerate(conc.ler_linhas(os.path.join(RAIZ, "docs/evolucao/revisao-humana.md"))):
        m = LINK.search(local)
        rm = re.match(r"`([^`]+)`\s*\((\w+)\)", regra)
        linhas.append({
            "id": i + 1, "rodada": rodada, "repo": repo,
            "regra": rm.group(1) if rm else regra, "severidade": rm.group(2) if rm else "",
            "local": m.group(1) if m else local, "url": m.group(2) if m else "",
            "agente": ag, "humano": hu if hu in ("VP", "FP", "?") else "",
        })
    conjuntos = json.load(open(os.path.join(RAIZ, "audit-rules/calibracao/conjuntos.json"), encoding="utf-8"))
    vazados = conferir_separacao(linhas, conjuntos)
    if vazados:
        print("recusado: a amostra cita repositório de validação ou reservado: " + ", ".join(vazados), file=sys.stderr)
        sys.exit(1)
    estado = json.load(open(os.path.join(RAIZ, "docs/evolucao/estado.json"), encoding="utf-8"))
    real = json.load(open(os.path.join(RAIZ, "audit-rules/calibracao/codigo-real.json"), encoding="utf-8"))
    saida = {
        "amostra": linhas,
        "pendencias": estado["pendencias"],
        "enxame": ler_enxame(pasta_enxame),
        "codigoReal": {"aprovado": bool(real.get("aprovado")), "repositorios": [r["repo"] for r in real["repositorios"]]},
    }
    destino = os.path.join(RAIZ, "audit-dashboard/src/pages/RevisaoHumana/dados.gerados.json")
    with open(destino, "w", encoding="utf-8") as f:
        json.dump(saida, f, ensure_ascii=False, indent=1)
        f.write("\n")
    enx = saida["enxame"]
    print("amostra=%d pendencias=%d codigo-real=%d enxame-stage=%s -> %s" % (len(linhas), len(estado["pendencias"]), len(real["repositorios"]), len(enx["stage"]) if enx else "sem clone", os.path.relpath(destino, RAIZ)))


if __name__ == "__main__":
    main()
