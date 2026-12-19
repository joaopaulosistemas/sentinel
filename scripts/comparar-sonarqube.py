#!/usr/bin/env python3
"""Compara os achados do Sentinel com os do SonarQube sobre o mesmo repositório.

Uso:
  comparar-sonarqube.py <log-sentinel> <log-sonarqube> <dono/repo> [--gabarito gabarito.json] [--tolerancia 3]

`log-sentinel` é o log do job da `Auditoria completa` e `log-sonarqube` o do job `Comparar com SonarQube` (ou os
TSV compactos). Os dois usam o mesmo formato de linha, lido por scripts/medir-volta.py. Só entram achados de
segurança e de bug: ruído de qualidade (ESLint, `console.log`, code smell do Sonar) fica fora da conta de
coincidência, mas aparece nos totais.

Dois achados coincidem quando estão no mesmo arquivo, a até `tolerancia` linhas. Regra e severidade não se comparam:
os ids e as escalas das duas ferramentas não são os mesmos. Com gabarito, mostra o recall de cada ferramenta
(o gabarito aceita as regras do Sentinel; o recall do Sonar conta qualquer achado na linha da falha).
"""
import importlib.util
import json
import pathlib
import sys

AQUI = pathlib.Path(__file__).resolve().parent
_spec = importlib.util.spec_from_file_location("medir_volta", AQUI / "medir-volta.py")
medir_volta = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(medir_volta)

RUIDO_SENTINEL = ("eslint-", "sentinel-ts-console-log")


FERRAMENTAS_DE_CODIGO = ("Opengrep", "Gitleaks")


def relevante_sentinel(achado):
    """Só o que o Sonar também analisa: regras de código (Opengrep) e segredos (Gitleaks). Dependências (Trivy),
    ESLint, higiene e duplicação ficam fora; `console.log` e afins são o que o Sonar chama de code smell."""
    return achado["ferramenta"] in FERRAMENTAS_DE_CODIGO and not achado["regra"].startswith(RUIDO_SENTINEL)


def relevante_sonar(achado):
    return "[CODE_SMELL]" not in achado.get("titulo", "")


def coincide(a, b, tolerancia):
    if not a["arquivo"].endswith(b["arquivo"]) and not b["arquivo"].endswith(a["arquivo"]):
        return False
    if a["linha"] is None or b["linha"] is None:
        return False
    return abs(a["linha"] - b["linha"]) <= tolerancia


def cruzar(sentinel, sonar, tolerancia=3):
    """Devolve (nos dois, só Sentinel, só Sonar) já filtrados por relevância."""
    s = [a for a in sentinel["achados"] if relevante_sentinel(a)]
    q = [a for a in sonar["achados"] if relevante_sonar(a)]
    ambos, so_sentinel = [], []
    usados = set()
    for a in s:
        par = next((i for i, b in enumerate(q) if i not in usados and coincide(a, b, tolerancia)), None)
        if par is None:
            so_sentinel.append(a)
        else:
            usados.add(par)
            ambos.append((a, q[par]))
    so_sonar = [b for i, b in enumerate(q) if i not in usados]
    return ambos, so_sentinel, so_sonar


def recall_sonar(sonar, gabarito, tolerancia):
    falhas = gabarito.get("falhas") or []
    acertos = []
    for f in falhas:
        tol = f.get("tolerancia", tolerancia)
        ok = any((not f.get("arquivo") or a["arquivo"].endswith(f["arquivo"]))
                 and (f.get("linha") is None or (a["linha"] is not None and abs(a["linha"] - f["linha"]) <= tol))
                 for a in sonar["achados"])
        acertos.append((f, ok))
    return acertos


def top(achados, n=8):
    contagem = {}
    for a in achados:
        contagem[a["regra"]] = contagem.get(a["regra"], 0) + 1
    return sorted(contagem.items(), key=lambda kv: -kv[1])[:n]


def relatorio(repo, sentinel, sonar, tolerancia=3, gabarito=None):
    ambos, so_sentinel, so_sonar = cruzar(sentinel, sonar, tolerancia)
    linhas = [f"# Sentinel x SonarQube: {repo}", "",
              f"- Sentinel: {sentinel['total']} achados no total, {len(ambos) + len(so_sentinel)} de código e segredos (Opengrep e Gitleaks)",
              f"- SonarQube: {sonar['total']} achados no total, {len(ambos) + len(so_sonar)} fora code smell",
              f"- Nos dois (mesmo arquivo, até {tolerancia} linhas): {len(ambos)}",
              f"- Só o Sentinel: {len(so_sentinel)}", f"- Só o SonarQube: {len(so_sonar)}", ""]
    if gabarito:
        falhas = gabarito.get("falhas") or []
        n = len(falhas)
        if n:
            sent = n - medir_volta_recall_perdidas(sentinel, gabarito)
            son = sum(1 for _, ok in recall_sonar(sonar, gabarito, tolerancia) if ok)
            for nome, k in (("Sentinel", sent), ("SonarQube", son)):
                lo, hi = medir_volta.wilson(k, n)
                linhas.append(f"- Recall do {nome} no gabarito: {k}/{n} = {100 * k / n:.0f} % (IC 95 % de Wilson: {100 * lo:.0f} a {100 * hi:.0f} %)")
            linhas.append("")
    linhas += ["## Só o Sentinel achou (regras mais frequentes)"] + [f"- {r}: {c}" for r, c in top(so_sentinel)]
    linhas += ["", "## Só o SonarQube achou (regras mais frequentes)"] + [f"- {r}: {c}" for r, c in top(so_sonar)]
    linhas += ["", "## Nos dois (exemplos)"] + [f"- {a['arquivo']}:{a['linha']} Sentinel `{a['regra']}` x Sonar `{b['regra']}`" for a, b in ambos[:15]]
    return "\n".join(linhas) + "\n"


def medir_volta_recall_perdidas(medida, gabarito):
    """Quantas falhas do gabarito o Sentinel perdeu (reaproveita a regra de acerto do medir-volta, sem imprimir)."""
    import contextlib
    import io
    with contextlib.redirect_stdout(io.StringIO()):
        perdidas = medir_volta.recall(medida, gabarito)
    return perdidas or 0


def main(argv):
    if len(argv) < 4:
        print(__doc__)
        return 2
    caminho_sentinel, caminho_sonar, repo = argv[1:4]
    tolerancia = int(argv[argv.index("--tolerancia") + 1]) if "--tolerancia" in argv else 3
    gabarito = json.load(open(argv[argv.index("--gabarito") + 1], encoding="utf-8")) if "--gabarito" in argv else None
    sentinel = medir_volta.extrair(caminho_sentinel, repo)
    sonar = medir_volta.extrair(caminho_sonar, repo)
    sys.stdout.write(relatorio(repo, sentinel, sonar, tolerancia, gabarito))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
