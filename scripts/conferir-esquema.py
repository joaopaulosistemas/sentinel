#!/usr/bin/env python3
"""Confere que o esquema do banco depois da subida da API (Flyway + Hibernate) é igual ao V1 do Flyway.
Se o Hibernate ainda precisou criar ou alterar algo, falta uma migração: o script lista a diferença e sai com 1.
Uso: conferir-esquema.py <pg_dump.sql> <V1__baseline.sql> [V2.sql V3.sql ...]
As migrações depois do V1 só entram pelo que mudam no esquema: DROP INDEX, ALTER COLUMN ... TYPE timestamp(6) with time zone
e ADD COLUMN (a coluna entra no CREATE TABLE do V1 (as colunas são comparadas em ordem alfabética), como o pg_dump a mostra).
Tabela, sequência e restrição criadas do zero por uma migração (V9 em diante) entram como estão, na forma do pg_dump."""
import re
import sys


def comandos_em_ordem(caminho):
    """Os comandos do arquivo na ordem em que aparecem (a ordem importa: ADD COLUMN vai para o fim da tabela)."""
    texto = open(caminho, encoding="utf-8").read()
    texto = re.sub(r"--[^\n]*", "", texto)
    saida = []
    for c in texto.split(";"):
        c = " ".join(c.split())
        if not c or c.startswith(("SET ", "SELECT pg_catalog")) or "flyway_schema_history" in c or c.startswith("\\"):
            continue
        saida.append(_normaliza(c))
    return saida


def comandos(caminho):
    return set(comandos_em_ordem(caminho))


def _normaliza(comando):
    """O pg_dump escreve o mesmo CHECK de enum de dois jeitos (ANY (ARRAY[...]) ou ANY ((ARRAY[...])::text[])).
    Reduz cada CHECK à coluna e aos valores, que é o que importa."""
    def reduz(m):
        valores = ",".join(sorted(re.findall(r"'([^']*)'", m.group(3))))
        return "CONSTRAINT %s CHECK (%s IN (%s))" % (m.group(1), m.group(2), valores)
    comando = re.sub(r"CONSTRAINT (\w+) CHECK \(\(\((\w+)\)::text = ANY (.*?\]\)?(?:::text\[\])?\))\)\)", reduz, comando)
    return _ordena_colunas(comando)


def _ordena_colunas(comando):
    """CREATE TABLE com as colunas em ordem alfabética: o Hibernate cria a tabela numa ordem e o Flyway (ADD COLUMN) em outra,
    e a ordem das colunas não é esquema. Constraints ficam depois das colunas, também ordenadas."""
    m = re.match(r"(CREATE TABLE \S+ \()(.*)(\s*\))$", comando)
    if not m:
        return comando
    partes, atual, nivel = [], "", 0
    for ch in m.group(2):
        nivel += ch == "("
        nivel -= ch == ")"
        if ch == "," and nivel == 0:
            partes.append(atual.strip())
            atual = ""
        else:
            atual += ch
    partes.append(atual.strip())
    colunas = sorted(x for x in partes if not x.startswith("CONSTRAINT "))
    restricoes = sorted(x for x in partes if x.startswith("CONSTRAINT "))
    return "%s %s )" % (m.group(1), ", ".join(colunas + restricoes))


def _aplica_fuso(v1, comando):
    """ALTER TABLE t ALTER COLUMN c TYPE timestamp(6) with time zone: a coluna do CREATE TABLE do V1 passa a ter fuso."""
    m = re.match(r"ALTER TABLE (?:ONLY )?(?:public\.)?(\w+) (.*)$", comando)
    if not m:
        return v1
    colunas = re.findall(r"ALTER COLUMN (\w+) TYPE timestamp\(6\) with time zone", m.group(2))
    if not colunas:
        return v1
    novo = set()
    for x in v1:
        if re.match(r"CREATE TABLE (?:public\.)?%s " % m.group(1), x):
            for col in colunas:
                x = re.sub(r"\b%s timestamp\(6\) without time zone" % col, "%s timestamp(6) with time zone" % col, x)
        novo.add(x)
    return novo


def _aplica_coluna(v1, comando):
    """ALTER TABLE t ADD COLUMN c tipo (uma coluna, sem IF NOT EXISTS: o V2 e o V4 só completam bancos antigos): a coluna entra no CREATE TABLE do V1 (as colunas são comparadas em ordem alfabética) (varchar(n) vira character varying(n))."""
    m = re.match(r"ALTER TABLE (?:ONLY )?(?:public\.)?(\w+) ADD COLUMN (?!IF NOT EXISTS)(\w+) ([^,]+)$", comando)
    if not m:
        return v1
    tipo = re.sub(r"\bvarchar\b", "character varying", m.group(3))
    novo = set()
    for x in v1:
        criar = re.match(r"(CREATE TABLE (?:public\.)?%s \()(.*?)(\s*\))$" % m.group(1), x)
        if criar:
            x = _ordena_colunas("%s%s, %s %s%s" % (criar.group(1), criar.group(2), m.group(2), tipo, criar.group(3)))
        novo.add(x)
    return novo


NOVO_OBJETO = re.compile(r"(CREATE TABLE|CREATE SEQUENCE|ALTER TABLE ONLY) (?!IF NOT EXISTS)(?:public\.)?\w+")


def _aplica_objeto_novo(v1, comando):
    """Tabela, sequência ou restrição que uma migração (depois do V1) cria do zero, escrita na forma do pg_dump
    (CREATE TABLE public.t (...), CREATE SEQUENCE public.s ..., ALTER TABLE ONLY public.t ADD CONSTRAINT ...). Entra no esquema esperado.
    O "IF NOT EXISTS" dos bancos antigos (V2, V4) não entra: o V1 já tem esses objetos."""
    if not NOVO_OBJETO.match(comando) or (comando.startswith("ALTER TABLE ONLY") and " ADD CONSTRAINT " not in comando):
        return v1
    return v1 | {comando}


def _migracao_de_banco_antigo(caminho):
    """Arquivo com bloco DO $...$ (V4): roda só em bancos que o Hibernate criou antes do Flyway; o que há dentro não é esquema novo."""
    return re.search(r"^\s*DO\s+\$", open(caminho, encoding="utf-8").read(), re.M) is not None


def main():
    if len(sys.argv) < 3:
        print(__doc__)
        return 2
    banco, v1 = comandos(sys.argv[1]), comandos(sys.argv[2])
    for extra in sys.argv[3:]:
        antigo = _migracao_de_banco_antigo(extra)
        for c in comandos_em_ordem(extra):
            if not antigo:
                v1 = _aplica_objeto_novo(v1, c)
            m = re.match(r"DROP INDEX (?:IF EXISTS )?(?:public\.)?(\w+)$", c)
            if m:
                v1 = {x for x in v1 if not re.match(r"CREATE (?:UNIQUE )?INDEX %s ON " % m.group(1), x)}
            v1 = _aplica_fuso(v1, c)
            v1 = _aplica_coluna(v1, c)
    so_banco, so_v1 = sorted(banco - v1), sorted(v1 - banco)
    for c in so_banco:
        print("Só no banco (falta migração):", c[:300])
    for c in so_v1:
        print("Só no V1:", c[:300])
    # Detalhe por coluna, para achar rápido o que difere dentro de uma tabela.
    for c in so_banco:
        m = re.match(r"CREATE TABLE (\S+) \((.*)\)$", c)
        par = next((v for v in so_v1 if v.startswith("CREATE TABLE %s " % m.group(1))), None) if m else None
        if m and par:
            a = [x.strip() for x in m.group(2).split(", ")]
            b = [x.strip() for x in re.match(r"CREATE TABLE \S+ \((.*)\)$", par).group(1).split(", ")]
            print("  %s: só no banco=%s | só no V1=%s | ordem igual=%s" % (m.group(1), [x for x in a if x not in b], [x for x in b if x not in a], [x for x in a if x in b] == [x for x in b if x in a]))
    return 1 if so_banco or so_v1 else 0


if __name__ == "__main__":
    sys.exit(main())
