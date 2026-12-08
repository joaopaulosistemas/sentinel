#!/usr/bin/env python3
"""Valida e lista as decisões da Mesa de decisão (docs/evolucao/decisoes-humanas.json).

A tela /revisao-humana baixa esse arquivo; quem comita é a pessoa. O ciclo lê a lista no início da volta
e o enxame recebe os comandos prontos. Este script não escreve em nenhuma fonte.

Uso: aplicar-decisoes-humanas.py [arquivo]            (valida e imprime o resumo e os comandos do enxame)
     aplicar-decisoes-humanas.py --check [arquivo]    (só valida; código de saída 1 se o arquivo for inválido)
"""
import json, pathlib, sys

RAIZ = pathlib.Path(__file__).resolve().parent.parent
PADRAO = RAIZ / "docs" / "evolucao" / "decisoes-humanas.json"
ORIGENS = {"enxame", "ciclo", "auditoria", "operacao"}
TIPOS = {"aprovado", "rejeitado", "registrado"}


def validar(dados):
    """Devolve a lista de problemas; vazia quando o arquivo está de acordo."""
    if not isinstance(dados, dict):
        return ["a raiz do arquivo precisa ser um objeto"]
    problemas = []
    if dados.get("versao") != 1:
        problemas.append("versao deve ser 1")
    decisoes = dados.get("decisoes")
    if not isinstance(decisoes, list):
        return problemas + ["decisoes deve ser uma lista"]
    vistos = set()
    for i, d in enumerate(decisoes):
        onde = f"decisoes[{i}]"
        if not isinstance(d, dict):
            problemas.append(f"{onde}: precisa ser um objeto")
            continue
        id_ = d.get("id")
        if not isinstance(id_, str) or not id_:
            problemas.append(f"{onde}: id ausente")
        elif id_ in vistos:
            problemas.append(f"{onde}: id repetido ({id_})")
        else:
            vistos.add(id_)
        if d.get("origem") not in ORIGENS:
            problemas.append(f"{onde}: origem deve ser uma de {sorted(ORIGENS)}")
        if d.get("tipo") not in TIPOS:
            problemas.append(f"{onde}: tipo deve ser um de {sorted(TIPOS)}")
        nota = d.get("nota")
        if not isinstance(nota, str):
            problemas.append(f"{onde}: nota deve ser texto")
        elif d.get("tipo") == "rejeitado" and not nota.strip():
            problemas.append(f"{onde}: rejeitar exige o motivo na nota")
        if not isinstance(d.get("em"), str) or not d.get("em"):
            problemas.append(f"{onde}: em (data da decisão) ausente")
        if "comando" in d and (d.get("origem") != "enxame" or d.get("tipo") == "registrado"):
            problemas.append(f"{onde}: comando só vale para aprovado ou rejeitado do enxame")
    return problemas


def resumo(dados):
    linhas = []
    por_tipo = {}
    for d in dados["decisoes"]:
        por_tipo[d["tipo"]] = por_tipo.get(d["tipo"], 0) + 1
    linhas.append(f"{len(dados['decisoes'])} decisões: " + (", ".join(f"{n} {t}" for t, n in sorted(por_tipo.items())) or "nenhuma"))
    comandos = [d["comando"] for d in dados["decisoes"] if d.get("comando")]
    if comandos:
        linhas.append("Rode no repositório do enxame:")
        linhas.extend(f"  {c}" for c in comandos)
    return linhas


def main(argv):
    so_validar = "--check" in argv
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
    if problemas:
        print(f"{caminho}: {len(problemas)} problema(s)", file=sys.stderr)
        for p in problemas:
            print(f"  - {p}", file=sys.stderr)
        return 1
    if so_validar:
        print(f"decisões humanas em dia ({len(dados['decisoes'])})")
    else:
        print("\n".join(resumo(dados)))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
