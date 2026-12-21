#!/usr/bin/env python3
"""Roda os testes Semgrep de UM pacote de regras e garante que NENHUMA regra ficou sem ser executada.

Uso: testar-pacote.py <pasta-do-pacote>        (ex.: audit-rules/packs/core-security)

O `semgrep --test` só liga um arquivo de teste ao arquivo de regras de mesmo nome (`x.yml` <-> `x.java`) e ignora em
silêncio o resto: teste "órfão" (sem `x.yml`) e teste de alvo YAML (`x.yml` precisa virar `x.test.yaml`) nunca rodavam, e
o CI mostrava "passou". Este script prepara uma configuração temporária em que:
  - arquivo de teste sem arquivo de regras de mesmo nome é pareado com TODAS as regras do pacote;
  - arquivo de teste YAML é copiado como `<nome>.test.yaml`;
e depois falha se alguma regra do pacote não aparece entre as verificações executadas, se não tem nenhum `ruleid:`
(caso que deve casar) ou se não tem nenhum `ok:` (caso parecido que NÃO deve casar: sem ele ninguém percebe quando a
regra passa a marcar código correto).
Motor: com o Opengrep no PATH, os testes rodam com `opengrep --taint-intrafile` (a mesma flag que a CI e o OWASP
Benchmark usam; sem ela um caso novo pode passar mesmo sem a correção que depende da análise de taint entre funções).
O Semgrep OSS não tem essa flag (só o Pro tem `--pro-intrafile`); sem Opengrep o script cai para `semgrep --test` sem a
flag e avisa. `TESTAR_PACOTE_MOTOR=semgrep|opengrep` força um dos dois. O `opengrep test` não serve (cruza TODA regra com TODO
arquivo de teste e ignora `nosemgrep`), então aqui o Opengrep faz a varredura (`scan`) de cada arquivo de regras com os
testes de mesmo nome (o pareamento do `semgrep --test`) e o script compara as linhas dos `ruleid:` com os achados.
Regras de arquivos `*-sql.yml` têm verificador próprio (testar-regex-sql.py) e ficam fora daqui, junto com os testes
que só falam delas. Arquivo de teste com apenas `ok:` (sem nenhum `ruleid:`) não é executado pelo `semgrep --test`
("No unit tests found"); aqui ele é conferido à parte: nenhuma regra citada em `ok:` pode casar nele.
"""
import glob
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile

import yaml

ANOTACAO = re.compile(r"(ruleid|ok):\s*([\w.\-]+)")
AMBIENTE = dict(os.environ, SEMGREP_SEND_METRICS="off", LC_ALL="C.UTF-8", PYTHONUTF8="1")


def motor():
    """Devolve 'opengrep' (com --taint-intrafile) ou 'semgrep' (sem a flag, que o Semgrep OSS não tem)."""
    pedido = os.environ.get("TESTAR_PACOTE_MOTOR", "").strip().lower()
    if pedido in ("opengrep", "semgrep"):
        return pedido
    return "opengrep" if shutil.which("opengrep") else "semgrep"


def comando_varredura(config, alvo):
    """Comando de `scan` (JSON) do motor escolhido, com a flag de taint entre funções quando o motor a tem."""
    if motor() == "opengrep":
        return ["opengrep", "--json", "--quiet", "--disable-version-check", "--taint-intrafile", "--config", config, alvo]
    return ["semgrep", "--json", "--metrics=off", "--disable-version-check", "--config", config, alvo]


def ids_do_arquivo(caminho):
    return [r["id"] for r in (yaml.safe_load(open(caminho, encoding="utf-8")) or {}).get("rules", []) or []]


def anotacoes(texto):
    """Devolve (ids com `ruleid:`, ids com `ok:`) de um arquivo de teste."""
    achados = ANOTACAO.findall(texto)
    return ({i.split(".")[-1] for k, i in achados if k == "ruleid"}, {i.split(".")[-1] for k, i in achados if k == "ok"})


def prepara(pacote, cfg, testes, negativos):
    """Monta as pastas temporárias; devolve (ids_das_regras, ids_com_ruleid, ids_com_ok, {arquivo_so_ok: ids_ok})."""
    todos = [f for f in sorted(glob.glob(os.path.join(pacote, "rules", "*.yml")))]
    sql_ids = {i for f in todos if f.endswith("-sql.yml") for i in ids_do_arquivo(f)}
    arquivos = [f for f in todos if not f.endswith("-sql.yml")]
    todas, por_arquivo = [], {}
    for f in arquivos:
        shutil.copy(f, cfg)
        stem = os.path.basename(f)[:-4]
        por_arquivo[stem] = ids_do_arquivo(f)
        todas += (yaml.safe_load(open(f, encoding="utf-8")) or {}).get("rules", []) or []
    anotados, com_ok, so_negativos = set(), set(), {}
    for nome in sorted(os.listdir(os.path.join(pacote, "tests"))):
        origem = os.path.join(pacote, "tests", nome)
        if not os.path.isfile(origem):
            continue
        stem, ext = os.path.splitext(nome)
        positivos, oks = anotacoes(open(origem, encoding="utf-8", errors="ignore").read())
        com_ok |= oks
        if (positivos | oks) and (positivos | oks) <= sql_ids:
            continue                                       # verificado por testar-regex-sql.py
        if oks and not positivos:
            shutil.copy(origem, os.path.join(negativos, nome))
            so_negativos[nome] = oks
            continue
        anotados |= positivos
        if stem not in por_arquivo:                       # teste órfão: vale para todas as regras do pacote
            with open(os.path.join(cfg, stem + ".yml"), "w", encoding="utf-8") as fh:
                yaml.safe_dump({"rules": todas}, fh, allow_unicode=True, sort_keys=False)
            por_arquivo[stem] = []
        destino = f"{stem}.test{ext}" if ext in (".yml", ".yaml") else nome
        shutil.copy(origem, os.path.join(testes, destino))
    ids = [i for stem, lista in por_arquivo.items() for i in lista]
    return ids, anotados, com_ok, so_negativos


def confere_negativos(cfg, negativos, esperados):
    """Roda as regras nos arquivos só-`ok:` e devolve os problemas (regra citada em `ok:` que casou)."""
    if not esperados:
        return []
    saida = subprocess.run(comando_varredura(cfg, negativos), capture_output=True, text=True, env=AMBIENTE)
    try:
        achados = json.loads(saida.stdout).get("results", [])
    except ValueError:
        return [f"o Semgrep não devolveu JSON ao conferir os casos `ok:` ({saida.stderr[-300:]})"]
    problemas = []
    for r in achados:
        arquivo, regra = os.path.basename(r["path"]), r["check_id"].split(".")[-1]
        if regra in esperados.get(arquivo, set()):
            problemas.append(f"{regra} casou em {arquivo}:{r['start']['line']}, que só tem casos `ok:`")
    return problemas


def _coleta(dados, executadas, falhas):
    for arquivo, v in (dados.get("results") or {}).items():
        for cid, c in (v.get("checks") or {}).items():
            executadas.add(cid.split(".")[-1])
            if not c.get("passed", False):
                falhas.append((cid.split(".")[-1], arquivo, c.get("matches", {}) and {k: m for k, m in c["matches"].items()}))


def _stem_do_teste(nome):
    stem = os.path.splitext(nome)[0]
    return stem[:-5] if stem.endswith(".test") else stem


LINHA_ANOTADA = re.compile(r"(?:^|[^A-Za-z0-9_])(ruleid|ok|todoruleid|todook):\s*([\w.\-]+(?:\s*,\s*[\w.\-]+)*)")


def linhas_esperadas(texto):
    """{regra: {linhas onde deve casar}} de um arquivo de teste: `ruleid: x` marca a linha seguinte; `ok: x` só
    registra que a regra é conferida no arquivo (nenhum achado dela é esperado onde não há `ruleid:`)."""
    esperadas = {}
    for n, linha in enumerate(texto.splitlines(), 1):
        for tipo, ids in LINHA_ANOTADA.findall(linha):
            if tipo.startswith("todo"):
                continue
            for i in (x.strip().split(".")[-1] for x in ids.split(",")):
                alvo = esperadas.setdefault(i, set())
                if tipo == "ruleid":
                    alvo.add(n + 1)
    return esperadas


def _executa_opengrep(cfg, testes):
    """Varredura do Opengrep com `--taint-intrafile`, um arquivo de regras por vez com os testes de mesmo nome.

    Não usa `opengrep test`: ele ignora `// nosemgrep` (o `scan` e o Sentinel respeitam) e cruza toda regra com todo
    arquivo. A comparação é a do `semgrep --test`: para cada regra anotada num arquivo, as linhas dos `ruleid:`
    (a linha seguinte ao comentário) têm de ser exatamente as linhas dos achados dela."""
    executadas, falhas = set(), []
    por_stem = {}
    for nome in sorted(os.listdir(testes)):
        por_stem.setdefault(_stem_do_teste(nome), []).append(nome)
    with tempfile.TemporaryDirectory() as iso:
        for stem, nomes in sorted(por_stem.items()):
            regras = os.path.join(cfg, stem + ".yml")
            if not os.path.isfile(regras):
                continue
            c, t = os.path.join(iso, "c"), os.path.join(iso, "t")
            for d in (c, t):
                shutil.rmtree(d, ignore_errors=True)
                os.makedirs(d)
            shutil.copy(regras, c)
            for nome in nomes:
                shutil.copy(os.path.join(testes, nome), t)
            saida = subprocess.run(comando_varredura(c, t), capture_output=True, text=True, env=AMBIENTE)
            try:
                dados = json.loads(saida.stdout)
            except ValueError:
                print(saida.stdout[-2000:], saida.stderr[-2000:])
                return None, None
            ids = set(ids_do_arquivo(regras))
            for e in dados.get("errors", []):
                if e.get("level") == "error":
                    falhas.append(("(motor)", regras, e.get("message", "")[:200]))
            achados = {}
            for r in dados.get("results", []):
                achados.setdefault((os.path.basename(r["path"]), r["check_id"].split(".")[-1]), set()).add(r["start"]["line"])
            for nome in nomes:
                texto = open(os.path.join(t, nome), encoding="utf-8", errors="ignore").read()
                for regra, esperado in sorted(linhas_esperadas(texto).items()):
                    if regra not in ids:
                        continue
                    executadas.add(regra)
                    obtido = achados.get((nome, regra), set())
                    if obtido != esperado:
                        falhas.append((regra, regras, {os.path.join(t, nome): {"expected_lines": sorted(esperado), "reported_lines": sorted(obtido)}}))
    return executadas, falhas


def executa(cfg, testes):
    if motor() == "opengrep":
        return _executa_opengrep(cfg, testes)
    if not os.environ.get("TESTAR_PACOTE_MOTOR"):
        print("aviso: Opengrep não encontrado; rodando `semgrep --test` SEM --taint-intrafile "
              "(a CI usa o Opengrep: instale com scripts/instalar-opengrep.sh)", file=sys.stderr)
    saida = subprocess.run(["semgrep", "--test", "--json", "--metrics=off", "--disable-version-check",
                            "--config", cfg, testes], capture_output=True, text=True, env=AMBIENTE)
    try:
        dados = json.loads(saida.stdout)
    except ValueError:
        print(saida.stdout[-2000:], saida.stderr[-2000:])
        return None, None
    executadas, falhas = set(), []
    _coleta(dados, executadas, falhas)
    return executadas, falhas


def ids_sql(pacote):
    """Ids das regras `*-sql.yml`, que têm verificador próprio e não entram na conta de `ids`."""
    return {i for f in glob.glob(os.path.join(pacote, "rules", "*-sql.yml")) for i in ids_do_arquivo(f)}


def verifica(pacote):
    """Devolve a lista de problemas do pacote (vazia = ok)."""
    problemas = []
    if not os.path.isdir(os.path.join(pacote, "tests")) or not os.path.isdir(os.path.join(pacote, "rules")):
        return problemas
    with tempfile.TemporaryDirectory() as tmp:
        cfg, testes, negativos = (os.path.join(tmp, d) for d in ("cfg", "casos", "negativos"))   # sem "tests/": o Semgrep ignora essa pasta
        for d in (cfg, testes, negativos):
            os.makedirs(d)
        ids, anotados, com_ok, so_negativos = prepara(pacote, cfg, testes, negativos)
        executadas, falhas = executa(cfg, testes)
        problemas += [f"{pacote}: {p}" for p in confere_negativos(cfg, negativos, so_negativos)]
    if executadas is None:
        return [f"{pacote}: o motor não devolveu JSON"]
    for cid, arquivo, detalhe in falhas:
        problemas.append(f"{pacote}: teste falhou: {cid} em {os.path.basename(arquivo)} {detalhe}")
    for i in sorted((anotados | com_ok) - set(ids) - ids_sql(pacote)):
        problemas.append(f"{pacote}: um teste cita a regra {i}, que não existe no pacote (renomeada, removida ou digitada errado)")
    for i in sorted(set(ids) - executadas):
        problemas.append(f"{pacote}: a regra {i} não foi executada por nenhum teste")
    for i in sorted(set(ids) - anotados):
        problemas.append(f"{pacote}: a regra {i} não tem nenhum caso `ruleid:` nos testes")
    for i in sorted(set(ids) - com_ok):
        problemas.append(f"{pacote}: a regra {i} não tem nenhum caso `ok:` (código parecido que não deve ser marcado)")
    return problemas


def main():
    if len(sys.argv) != 2:
        print(__doc__)
        return 2
    problemas = verifica(sys.argv[1].rstrip("/"))
    for p in problemas:
        print(" -", p)
    print(f"{sys.argv[1]}: {len(problemas)} problema(s)")
    return 1 if problemas else 0


if __name__ == "__main__":
    sys.exit(main())
