#!/usr/bin/env python3
"""Gera o `metricas-enxame.json` que a CI publica para o enxame de evolução (contrato em joaopaulosistemas/sentinel-enxame,
specs/001-enxame-de-evolucao/contracts/metricas-enxame.md).

Uso: metricas-enxame.py --commit <sha> [--benchmark <json>] [--pacotes audit-rules/packs]
                         [--jscpd <jscpd-report.json> --alterados <lista.txt>] [--saida metricas-enxame.json]

Campos (número não medido = null; o Verificador do enxame veta o PR quando falta número):
  recall_validacao  % de casos vulneráveis detectados no conjunto de VALIDAÇÃO do OWASP Benchmark
                    (saída de `benchmark-owasp.py --conjunto validacao --json`), somando todas as categorias;
  falso_positivo    % de casos seguros marcados no mesmo conjunto (até a spec 004 trazer a amostra revisada em código real);
  regras_sem_teste  ids das regras dos pacotes com testes (`rules/` e `tests/`) que não têm nenhum caso `ruleid:` ou nenhum `ok:`
                    (mesma exigência de testar-pacote.py; `*-sql.yml` fica fora, como lá);
  duplicacao_pct    % das linhas dos arquivos de código ALTERADOS no PR que o jscpd acusa como duplicadas.
Só biblioteca padrão; lê arquivos e não executa nada.
"""
import argparse
import json
import pathlib
import re
import sys

RAIZ = pathlib.Path(__file__).resolve().parent.parent
ANOTACAO = re.compile(r"(ruleid|ok):\s*([\w.\-]+)")
ID_REGRA = re.compile(r"^\s*-\s*id:\s*['\"]?([\w.\-]+)", re.M)
EXTENSOES_CODIGO = (".java", ".ts", ".tsx", ".js", ".jsx", ".mjs", ".css", ".scss", ".html")


def recall_e_fp(benchmark):
    """(recall %, falso positivo %) a partir das contagens por categoria de benchmark-owasp.py --json."""
    if benchmark.get("conjunto") != "validacao":
        raise ValueError(f"o benchmark precisa ser do conjunto de validação, não '{benchmark.get('conjunto')}'")
    cats = benchmark["categorias"].values()
    vuln, seguro = sum(c["vuln"] for c in cats), sum(c["seguro"] for c in cats)
    tp, fp = sum(c["tp"] for c in cats), sum(c["fp"] for c in cats)
    return (round(100 * tp / vuln, 1) if vuln else None, round(100 * fp / seguro, 1) if seguro else None)


def regras_sem_teste(pacotes):
    faltam = set()
    for pacote in sorted(p for p in pathlib.Path(pacotes).iterdir() if (p / "rules").is_dir() and (p / "tests").is_dir()):
        ids = set()
        for arq in sorted((pacote / "rules").glob("*.yml")):
            if arq.name.endswith("-sql.yml"):
                continue
            ids |= set(ID_REGRA.findall(arq.read_text(encoding="utf-8")))
        com_ruleid, com_ok = set(), set()
        for arq in sorted(p for p in (pacote / "tests").rglob("*") if p.is_file()):
            try:
                texto = arq.read_text(encoding="utf-8")
            except UnicodeDecodeError:
                continue
            for tipo, ident in ANOTACAO.findall(texto):
                (com_ruleid if tipo == "ruleid" else com_ok).add(ident.split(".")[-1])
        faltam |= {i for i in ids if i not in com_ruleid or i not in com_ok}
    return sorted(faltam)


def duplicacao(relatorio, alterados, raiz=RAIZ):
    """% de linhas duplicadas (jscpd) dentro dos arquivos de código alterados; sem código alterado, 0.0."""
    codigo = sorted({a for a in alterados if a.endswith(EXTENSOES_CODIGO) and (raiz / a).is_file()})
    if not codigo:
        return 0.0
    total = sum(len((raiz / a).read_text(encoding="utf-8", errors="replace").splitlines()) for a in codigo)
    if not total:
        return 0.0
    duplicadas = {a: set() for a in codigo}
    for d in relatorio.get("duplicates", []):
        for lado in ("firstFile", "secondFile"):
            f = d.get(lado) or {}
            nome = str(f.get("name", "")).lstrip("./")
            if nome in duplicadas:
                duplicadas[nome].update(range(int(f.get("start", 0)), int(f.get("end", 0)) + 1))
    return round(100 * sum(len(v) for v in duplicadas.values()) / total, 1)


def montar(commit, benchmark=None, pacotes=None, jscpd=None, alterados=None, raiz=RAIZ):
    recall, fp = recall_e_fp(benchmark) if benchmark is not None else (None, None)
    return {
        "versao": 1, "commit": commit, "recall_validacao": recall, "falso_positivo": fp,
        "regras_sem_teste": regras_sem_teste(pacotes) if pacotes else None,
        "duplicacao_pct": duplicacao(jscpd, alterados, raiz) if jscpd is not None and alterados is not None else None,
    }


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--commit", required=True); ap.add_argument("--benchmark"); ap.add_argument("--pacotes")
    ap.add_argument("--jscpd"); ap.add_argument("--alterados"); ap.add_argument("--saida", default="metricas-enxame.json")
    a = ap.parse_args(argv)
    if not re.fullmatch(r"[0-9a-f]{40}", a.commit):
        print(f"ERRO: commit '{a.commit}' não é um sha completo")
        return 2
    ler = lambda c: json.loads(pathlib.Path(c).read_text(encoding="utf-8")) if c and pathlib.Path(c).exists() else None
    alterados = None
    if a.alterados and pathlib.Path(a.alterados).exists():
        alterados = [l.strip() for l in pathlib.Path(a.alterados).read_text(encoding="utf-8").splitlines() if l.strip()]
    jscpd = ler(a.jscpd)
    if a.jscpd and jscpd is None and alterados is not None:
        jscpd = {"duplicates": []} if not [x for x in alterados if x.endswith(EXTENSOES_CODIGO)] else None
    m = montar(a.commit, ler(a.benchmark), a.pacotes, jscpd, alterados)
    pathlib.Path(a.saida).write_text(json.dumps(m, ensure_ascii=False, indent=1, sort_keys=True) + "\n", encoding="utf-8")
    ausentes = [k for k, v in m.items() if v is None]
    print(f"metricas-enxame: recall {m['recall_validacao']}%, falso positivo {m['falso_positivo']}%, "
          f"{len(m['regras_sem_teste'] or [])} regra(s) sem teste, duplicação {m['duplicacao_pct']}%"
          + (f" | não medidos: {', '.join(ausentes)}" if ausentes else ""))
    return 0


if __name__ == "__main__":
    sys.exit(main())
