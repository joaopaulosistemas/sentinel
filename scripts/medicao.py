#!/usr/bin/env python3
"""Régua do Sentinel Premium (spec 003, Medição e prova): relatório, comparação, reservado, amostra, revisão e lacunas.

Uso (sempre `python3 -I scripts/medicao.py <subcomando> ...`; detalhes em specs/003-medicao-e-prova/contracts/cli.md):
  relatorio --conjunto treino|validacao|reservado --medidas <pasta> [--marco <nome>] [--motivo <texto>]
            [--saida <pasta>] [--benchmark <json>] [--precisao <md>] [--data AAAA-MM-DD] [--rotulo <texto>]
  comparar  --proposta <json> --antes <medicao.json> --depois <medicao.json> [--saida <arquivo>]
  reservado consultas [--versao <v>]
  reservado promover <repo> --motivo <texto> [--sim]
  amostra   --codigo-real <json> --achados <pasta> --n <int> --semente <int> --saida <md> [--cego]
  revisao   --arquivo <revisao-humana.md> [--minimo-amostra 20]
  lacunas   --medicao <json>
  medida    --pasta <saída de auditoria-completa.sh> --repo <url ou dono/nome>   (grava <pasta>/medida.json)

Códigos de saída: 0 sucesso; 1 falha de conteúdo (veredito "sai", dado inconsistente); 2 uso incorreto;
3 entrada incomparável ou sem medida (comparação recusada, "inconclusivo", nada a medir).

Só biblioteca padrão e só análise estática: este módulo lê arquivos e nunca executa código de repositório auditado.
Mesmas entradas dão arquivos idênticos (JSON com chaves ordenadas, indentação 1 e `\\n` final).
"""
import argparse
import datetime
import hashlib
import json
import math
import pathlib
import random
import re
import sys

RAIZ = pathlib.Path(__file__).resolve().parent.parent
CAL = RAIZ / "audit-rules" / "calibracao"
SAIDA_PADRAO = RAIZ / "docs" / "evolucao" / "medicao"

# Escopo fixo da constituição (princípio VI). Pilha fora daqui é erro em repositorios.json.
ESCOPO = ("JAVA", "SPRING", "QUARKUS", "ANGULAR", "REACT", "VUE", "TYPESCRIPT", "JAVASCRIPT", "HTML", "CSS",
          "DOCKER", "KUBERNETES", "SQL")
GRUPOS = ("treino", "validacao", "reservado")
ORIGENS = ("proposital", "real")
AMOSTRA_MINIMA = 20          # FR-002: único critério de "amostra pequena" do relatório
TOLERANCIA_PADRAO = 0.02     # FR-010: queda máxima por categoria quando a proposta não diz outra
REAMOSTRAGENS = 10000
CONCORDANCIA_MINIMA = 0.80
CHAVES_PROIBIDAS_RESERVADO = ("achados", "arquivo", "linha")


class ErroDeDados(Exception):
    """Dado inconsistente: vira mensagem útil e código de saída 1."""


# ---------------------------------------------------------------- estatística

def wilson(k, n, z=1.96):
    """Intervalo de 95% de Wilson para k acertos em n (mesma fórmula de medir-volta.py). n = 0 devolve (0, 0)."""
    if n <= 0:
        return 0.0, 0.0
    p = k / n
    den = 1 + z * z / n
    centro = (p + z * z / (2 * n)) / den
    meia = z * math.sqrt(p * (1 - p) / n + z * z / (4 * n * n)) / den
    return max(0.0, centro - meia), min(1.0, centro + meia)


def amostra_pequena(n):
    return n < AMOSTRA_MINIMA


def taxa(k, n):
    """Taxa com numerador, denominador e faixa de 95% (FR-002); sem casos, o valor é None, nunca zero."""
    lo, hi = wilson(k, n)
    return {"k": k, "n": n, "valor": round(k / n, 4) if n else None, "ic95": [round(lo, 4), round(hi, 4)],
            "amostra_pequena": amostra_pequena(n)}


def _percentil(ordenados, q):
    pos = (len(ordenados) - 1) * q
    baixo, alto = math.floor(pos), math.ceil(pos)
    return ordenados[baixo] + (ordenados[alto] - ordenados[baixo]) * (pos - baixo)


def bootstrap_pareado(antes, depois, semente, reamostragens=REAMOSTRAGENS):
    """Diferença média (depois - antes) de observações pareadas, com intervalo de 95% por bootstrap percentil."""
    if len(antes) != len(depois):
        raise ErroDeDados(f"bootstrap pareado exige listas do mesmo tamanho ({len(antes)} × {len(depois)})")
    if not antes:
        raise ErroDeDados("bootstrap pareado sem observações")
    dif = [d - a for a, d in zip(antes, depois)]
    n = len(dif)
    rnd = random.Random(semente)
    medias = sorted(sum(dif[rnd.randrange(n)] for _ in range(n)) / n for _ in range(reamostragens))
    return {"valor": round(sum(dif) / n, 4), "ic95": [round(_percentil(medias, 0.025), 4), round(_percentil(medias, 0.975), 4)],
            "n": n}


# ---------------------------------------------------------------- dados

def ler_json(caminho):
    return json.loads(pathlib.Path(caminho).read_text(encoding="utf-8"))


def gravar_json(caminho, dados):
    caminho = pathlib.Path(caminho)
    caminho.parent.mkdir(parents=True, exist_ok=True)
    caminho.write_text(json.dumps(dados, ensure_ascii=False, indent=1, sort_keys=True) + "\n", encoding="utf-8")


def carregar_conjuntos(cal=CAL):
    """grupo -> conjunto de repositórios, a partir de conjuntos.json (+ descobertos.txt no treino)."""
    c = ler_json(cal / "conjuntos.json")
    desc = cal / "descobertos.txt"
    descobertos = [l.strip() for l in desc.read_text(encoding="utf-8").splitlines()
                   if l.strip() and not l.startswith("#")] if desc.exists() else []
    return {
        "treino": set(c["treino"]["repositorios_fixos"]) | set(descobertos),
        "validacao": set(c["validacao"]["repositorios_fixos"]),
        "reservado": set(c.get("reservado", {}).get("repositorios_fixos", [])),
    }


def validar_repositorios(registros, grupos):
    """Regras 1 a 3 de contracts/arquivos.md. Devolve a lista de erros (vazia = ok)."""
    erros, vistos = [], {}
    for r in registros:
        nome = r.get("repo", "?")
        if nome in vistos:
            erros.append(f"{nome}: aparece duas vezes em repositorios.json")
        vistos[nome] = r
        if r.get("grupo") not in GRUPOS:
            erros.append(f"{nome}: grupo '{r.get('grupo')}' inválido (use {', '.join(GRUPOS)})")
        if r.get("origem") not in ORIGENS:
            erros.append(f"{nome}: origem '{r.get('origem')}' inválida (use {', '.join(ORIGENS)})")
        pilhas = r.get("pilhas") or []
        if not pilhas:
            erros.append(f"{nome}: sem pilhas")
        for p in pilhas:
            if p not in ESCOPO:
                erros.append(f"{nome}: pilha '{p}' fora do escopo fixo da constituição")
        commit = r.get("commit")
        if commit is not None and not re.fullmatch(r"[0-9a-f]{40}", str(commit)):
            erros.append(f"{nome}: commit '{commit}' não tem 40 caracteres hexadecimais")
    em_conjuntos = {}
    for g, repos in grupos.items():
        for repo in repos:
            if repo in em_conjuntos:
                erros.append(f"{repo}: está em dois grupos de conjuntos.json ({em_conjuntos[repo]} e {g})")
            em_conjuntos.setdefault(repo, g)
    for repo, g in sorted(em_conjuntos.items()):
        if repo not in vistos:
            erros.append(f"{repo}: está em conjuntos.json ({g}) e não tem registro em repositorios.json")
        elif vistos[repo].get("grupo") != g:
            erros.append(f"{repo}: grupo '{vistos[repo].get('grupo')}' em repositorios.json, mas '{g}' em conjuntos.json")
    for repo in sorted(set(vistos) - set(em_conjuntos)):
        erros.append(f"{repo}: está em repositorios.json e em nenhum grupo de conjuntos.json")
    return erros


def carregar_repositorios(cal=CAL):
    regs = ler_json(cal / "repositorios.json")["repositorios"]
    erros = validar_repositorios(regs, carregar_conjuntos(cal))
    if erros:
        raise ErroDeDados("repositorios.json inconsistente:\n  " + "\n  ".join(erros))
    return {r["repo"]: r for r in regs}


def registrar_correcao(caminho, campo, novo, motivo, data):
    """FR-015: troca `campo` por `novo` em um JSON versionado e guarda o valor anterior em `historico`."""
    d = ler_json(caminho)
    if not str(motivo).strip():
        raise ErroDeDados("correção sem motivo")
    antes = d.get(campo)
    d.setdefault("historico", []).append({"data": data, "motivo": motivo, "campo": campo, "antes": antes, "depois": novo})
    d[campo] = novo
    gravar_json(caminho, d)
    return d


# ---------------------------------------------------------------- medidas e gabaritos

def ler_medidas(pasta):
    """repo -> medida (formato de medir-volta.py extrair + campos da spec 003)."""
    medidas = {}
    for arq in sorted(pathlib.Path(pasta).glob("*.json")):
        d = ler_json(arq)
        if "repo" in d:
            medidas[d["repo"]] = d
    return medidas


def carregar_limites(cal=CAL):
    """FR-018: limites de tempo e memória por repositório (fixados pelo João antes da linha de base)."""
    caminho = cal / "limites.json"
    d = ler_json(caminho) if caminho.exists() else {}
    return {"tempo_max_s": d.get("tempo_max_s"), "memoria_max_mb": d.get("memoria_max_mb"), "fixados_por": d.get("fixados_por"),
            "fixados_em": d.get("fixados_em")}


def limites_fixados(limites):
    return limites["tempo_max_s"] is not None and limites["memoria_max_mb"] is not None and bool(limites["fixados_por"])


def motivo_incompleta(medida, limites=None):
    limites = limites or {}
    if limites.get("tempo_max_s") is not None and (medida.get("duracao_s") or 0) > limites["tempo_max_s"]:
        return f"estourou o limite de tempo ({medida.get('duracao_s')} s > {limites['tempo_max_s']} s)"
    if limites.get("memoria_max_mb") is not None and (medida.get("memoria_mb") or 0) > limites["memoria_max_mb"]:
        return f"estourou o limite de memória ({medida.get('memoria_mb')} MB > {limites['memoria_max_mb']} MB)"
    if "completa" not in medida:
        return "medida sem o campo `completa` (formato anterior à spec 003)"
    if not medida["completa"]:
        return medida.get("motivo_incompleta") or "auditoria incompleta, sem motivo registrado"
    return None


def pasta_gabaritos(conjunto, cal=CAL):
    return cal / "gabaritos" / {"treino": "", "validacao": "validacao", "reservado": "reservado"}[conjunto]


def ler_gabaritos(conjunto, cal=CAL):
    gab = {}
    for arq in sorted(pasta_gabaritos(conjunto, cal).glob("*.json")):
        d = ler_json(arq)
        if "repo" in d:
            gab[d["repo"]] = d
    return gab


def acertou(falha, achados):
    """Mesma regra de acerto de medir-volta.py recall: arquivo (sufixo), linha com tolerância e regras (sufixo)."""
    tol = falha.get("tolerancia", 3)
    for a in achados:
        if falha.get("arquivo") and not str(a.get("arquivo", "")).endswith(falha["arquivo"]):
            continue
        if falha.get("linha") is not None and (a.get("linha") is None or abs(a["linha"] - falha["linha"]) > tol):
            continue
        if falha.get("regras") and not any(str(a.get("regra", "")).endswith(r) for r in falha["regras"]):
            continue
        return True
    return False


def categoria_da_falha(falha):
    return str(falha.get("cwe") or "sem-cwe").upper()


def ler_benchmark(caminho):
    """JSON de `benchmark-owasp.py --json`: categorias e, por caso, categoria, se é vulnerável e se foi detectado."""
    d = ler_json(caminho)
    if "casos" not in d or "categorias" not in d:
        raise ErroDeDados(f"{caminho}: não é a saída de benchmark-owasp.py --json")
    return d


def nome_do_repo(url):
    m = re.search(r"github\.com[/:]([^/]+/[^/]+?)(?:\.git)?/?$", url)
    return m.group(1) if m else url


def ler_resumo(texto):
    """Campos `- Chave: valor` do resumo.md de auditoria-completa.sh (Duração (s), Arquivos de código...)."""
    campos = {}
    for linha in texto.splitlines():
        m = re.match(r"- ([^:]+): (.*)$", linha)
        if m:
            campos[m.group(1).strip()] = m.group(2).strip()
    return campos


def _inteiro(v):
    return int(v) if v is not None and re.fullmatch(r"\d+", str(v)) else None


def medida_da_auditoria(auditoria, achados, resumo, repo):
    """Converte a saída de auditoria-completa.sh no formato de medida da spec 003 (contracts/arquivos.md)."""
    motivos = list(auditoria.get("incompleteReasons") or [])
    if auditoria.get("status") != "COMPLETED":
        motivos.insert(0, f"auditoria terminou como {auditoria.get('status')}")
    sev = {}
    for x in achados:
        sev[x.get("severity")] = sev.get(x.get("severity"), 0) + 1
    return {
        "repo": nome_do_repo(repo), "commit": auditoria.get("commitSha"),
        "completa": not motivos and not auditoria.get("incomplete"),
        "motivo_incompleta": "; ".join(motivos) or ("auditoria marcada como incompleta" if auditoria.get("incomplete") else None),
        "duracao_s": _inteiro(resumo.get("Duração (s)")), "arquivos": _inteiro(resumo.get("Arquivos de código")),
        "linhas_de_codigo": auditoria.get("linesOfCode"),
        "nota": (auditoria.get("riskScore") or {}).get("overall"), "total": len(achados),
        "porSeveridade": dict(sorted((str(k), v) for k, v in sev.items())),
        "achados": sorted(({"sev": x.get("severity"), "ferramenta": x.get("toolSource"), "regra": x.get("ruleId"),
                            "arquivo": x.get("filePath"), "linha": x.get("lineNumber")} for x in achados),
                          key=lambda a: (str(a["arquivo"]), a["linha"] or 0, str(a["regra"]))),
    }


# ---------------------------------------------------------------- relatório (US1)

def montar_medicao(conjunto, medidas, gabaritos, repositorios, data, versao, benchmark=None, marco=None,
                   rotulo=None, precisao=None, limites=None):
    reservado = conjunto == "reservado"
    do_grupo = {r: reg for r, reg in repositorios.items() if reg["grupo"] == conjunto}
    categorias, casos_por_cat, pendencias, tempo, excluidos = {}, {}, [], {}, {"codigo_gerado": 0, "terceiros": 0}
    pilha_medida = {p: set() for p in ESCOPO}
    commits, ferramentas = {}, {}
    for repo, reg in sorted(do_grupo.items()):
        commits[repo] = reg.get("commit")
        m = medidas.get(repo)
        if m is None:
            continue
        motivo = motivo_incompleta(m, limites)
        if m.get("duracao_s") is not None:
            tempo[repo] = {"duracao_s": m.get("duracao_s"), "arquivos": m.get("arquivos")}
        for ferr, v in sorted((m.get("versoes_ferramentas") or {}).items()):
            ferramentas.setdefault(ferr, set()).add(v)
        if m.get("commit") and reg.get("commit") and m["commit"] != reg["commit"]:
            motivo = motivo or f"medido no commit {m['commit'][:12]}, mas repositorios.json fixa {reg['commit'][:12]}"
        if motivo:
            pendencias.append({"repo": repo, "motivo": motivo})
            continue
        achados = []
        for a in m.get("achados") or []:
            origem = a.get("origem_codigo")
            if origem == "gerado":
                excluidos["codigo_gerado"] += 1
            elif origem == "terceiros":
                excluidos["terceiros"] += 1
            else:
                achados.append(a)
        for chave in ("codigo_gerado", "terceiros"):
            excluidos[chave] += int((m.get("excluidos") or {}).get(chave, 0))
        g = gabaritos.get(repo)
        if not g or not g.get("falhas"):
            pendencias.append({"repo": repo, "motivo": "sem gabarito com falhas conhecidas"})
            continue
        for i, f in enumerate(g["falhas"]):
            if f.get("lacuna-sem-regra"):
                continue
            cat = categoria_da_falha(f)
            casos_por_cat.setdefault(cat, {})[f"{repo}#{i + 1}"] = 1 if acertou(f, achados) else 0
            for p in reg["pilhas"]:
                pilha_medida[p].add(cat)
    for cat, casos in sorted(casos_por_cat.items()):
        tp = sum(casos.values())
        categorias[cat] = {"fonte": "gabaritos", "casos": len(casos), "tp": tp, "fp": None,
                           "taxa_acerto": taxa(tp, len(casos)), "taxa_alarme_falso": None}
    if benchmark is not None and not reservado:
        for cat, t in sorted(benchmark["categorias"].items()):
            chave = f"owasp-{cat}"
            casos = {c: int(v["detectado"]) for c, v in benchmark["casos"].items() if v["categoria"] == cat and v["vulneravel"]}
            casos_por_cat[chave] = casos
            categorias[chave] = {"fonte": f"OWASP Benchmark ({benchmark.get('conjunto', 'todos')})", "casos": t["vuln"] + t["seguro"],
                                 "tp": t["tp"], "fp": t["fp"], "taxa_acerto": taxa(t["tp"], t["vuln"]),
                                 "taxa_alarme_falso": taxa(t["fp"], t["seguro"])}
            pilha_medida["JAVA"].add(chave)
    por_pilha = {}
    for p in ESCOPO:
        repos_p = [r for r, reg in do_grupo.items() if p in reg["pilhas"]]
        if pilha_medida[p]:
            por_pilha[p] = {"estado": "medida", "categorias": sorted(pilha_medida[p]), "repositorios": len(repos_p)}
        elif not repos_p:
            por_pilha[p] = {"estado": "sem-medida", "motivo": "nenhum repositório do conjunto com esta pilha", "repositorios": 0}
        elif not any(gabaritos.get(r, {}).get("falhas") for r in repos_p):
            por_pilha[p] = {"estado": "sem-medida", "motivo": "nenhum repositório desta pilha tem gabarito", "repositorios": len(repos_p)}
        else:
            por_pilha[p] = {"estado": "sem-medida", "motivo": "nenhuma medida completa dos repositórios com gabarito",
                            "repositorios": len(repos_p)}
    medidas_validas = [c for c in categorias.values()]
    total_tp = sum(c["tp"] for c in medidas_validas)
    total_casos = sum(c["taxa_acerto"]["n"] for c in medidas_validas)
    ident = f"{data.replace('-', '')}-{rotulo or ('marco-' + marco if marco else conjunto)}"
    medicao = {
        "id": ident, "conjunto": conjunto, "data": data, "marco": marco, "versao_sentinel": versao,
        "versoes_ferramentas": {k: sorted(v)[0] if len(v) == 1 else sorted(v) for k, v in sorted(ferramentas.items())},
        "proposta_sha256": None, "repositorios": commits,
        "por_pilha": por_pilha, "categorias": categorias,
        "geral": {"taxa_acerto": taxa(total_tp, total_casos)},
        "tempo": {"agregado_s": sum(t["duracao_s"] or 0 for t in tempo.values()), "por_repositorio": tempo},
        "excluidos": excluidos, "pendencias": pendencias, "limites": limites or {},
        "lacunas": lacunas(por_pilha, do_grupo),
        "verificado": [], "nao_verificado": [],
    }
    if not reservado:
        medicao["casos"] = {cat: dict(sorted(c.items())) for cat, c in sorted(casos_por_cat.items())}
    if precisao is not None:
        medicao["precisao"] = precisao
    medicao["verificado"] = [
        f"{sum(1 for r in do_grupo if r in medidas) - len(pendencias)} de {len(do_grupo)} repositórios do conjunto {conjunto} "
        "com medida completa e gabarito",
        "toda taxa traz numerador, denominador e faixa de 95% de Wilson",
    ] + (["OWASP Benchmark: casos do conjunto " + benchmark.get("conjunto", "todos")] if benchmark is not None and not reservado else [])
    medicao["nao_verificado"] = [f"{p['repo']}: {p['motivo']}" for p in pendencias] + \
        [f"pilha {p}: {v['motivo']}" for p, v in por_pilha.items() if v["estado"] == "sem-medida"] + \
        ["precisão em código real depende dos vereditos humanos de revisao-humana.md (SC-008)"]
    if reservado:
        conferir_sem_achados(medicao)
    return medicao


def conferir_sem_achados(dados, caminho="medição do reservado"):
    """FR-006: medição do reservado guarda só contagens; nenhuma chave achados, arquivo ou linha."""
    def visita(x, onde):
        if isinstance(x, dict):
            for k, v in x.items():
                if k in CHAVES_PROIBIDAS_RESERVADO:
                    raise ErroDeDados(f"{caminho}: chave '{k}' em {onde} (o reservado só guarda contagens)")
                visita(v, f"{onde}.{k}")
        elif isinstance(x, list):
            for i, v in enumerate(x):
                visita(v, f"{onde}[{i}]")
    visita(dados, "raiz")


def _fmt_taxa(t):
    if not t or t["valor"] is None:
        return "sem medida"
    aviso = " ⚠️ amostra pequena" if t["amostra_pequena"] else ""
    return f"{100 * t['valor']:.1f}% ({t['k']}/{t['n']}; IC 95% {100 * t['ic95'][0]:.1f}–{100 * t['ic95'][1]:.1f}%){aviso}"


def markdown_medicao(m):
    l = [f"# Medição {m['id']}", "",
         f"- Conjunto: {m['conjunto']}" + (f" (marco {m['marco']})" if m.get("marco") else ""),
         f"- Data: {m['data']}", f"- Versão do Sentinel: {m['versao_sentinel']}",
         "- Ferramentas: " + (", ".join(f"{k} {v}" for k, v in m["versoes_ferramentas"].items()) or "não informadas pelas medidas"),
         f"- Detecção geral: {_fmt_taxa(m['geral']['taxa_acerto'])}", "",
         "## Por pilha", "", "| Pilha | Estado | Repositórios | Categorias ou motivo |", "|---|---|---:|---|"]
    for p, v in m["por_pilha"].items():
        l.append(f"| {p} | {v['estado']} | {v['repositorios']} | {', '.join(v['categorias']) if v['estado'] == 'medida' else v['motivo']} |")
    l += ["", "## Repositórios e commits", "", "| Repositório | Commit |", "|---|---|"]
    l += [f"| {r} | {c or 'não fixado'} |" for r, c in m["repositorios"].items()]
    l += ["", "## Por categoria", "", "| Categoria | Fonte | Casos | Detecção | Alarme falso |", "|---|---|---:|---|---|"]
    for c, v in m["categorias"].items():
        l.append(f"| {c} | {v['fonte']} | {v['casos']} | {_fmt_taxa(v['taxa_acerto'])} | {_fmt_taxa(v['taxa_alarme_falso'])} |")
    l += ["", "## Tempo e tamanho", "", f"Tempo total: {m['tempo']['agregado_s']} s.", ""]
    if m["tempo"]["por_repositorio"]:
        l += ["| Repositório | Duração (s) | Arquivos |", "|---|---:|---:|"]
        l += [f"| {r} | {t['duracao_s']} | {t['arquivos'] if t['arquivos'] is not None else '—'} |" for r, t in m["tempo"]["por_repositorio"].items()]
    else:
        l.append("Nenhuma medida trouxe `duracao_s`.")
    lim = m.get("limites") or {}
    l.append(f"Limites por repositório: tempo {lim.get('tempo_max_s') or 'não fixado'} s, memória {lim.get('memoria_max_mb') or 'não fixada'} MB.")
    l += ["", f"Excluídos da conta: {m['excluidos']['codigo_gerado']} achados em código gerado e {m['excluidos']['terceiros']} em código de terceiros.", ""]
    if m.get("precisao"):
        pr = m["precisao"]
        l += ["## Precisão revisada", "", f"Revisados por pessoa: {pr['preenchidas']} de {pr['total']}; pendentes: {pr['pendentes']}.", ""]
    l += ["## Lacunas de medição", ""]
    l += [f"{x['prioridade']}. {x['pilha']}: {x['falta']}" for x in m["lacunas"]] or ["Nenhuma."]
    l += ["", "## Verificado", ""] + [f"- {x}" for x in m["verificado"]]
    l += ["", "## NÃO verificado", ""] + [f"- {x}" for x in m["nao_verificado"]]
    return "\n".join(l) + "\n"


def versao_sentinel():
    pacote = RAIZ / "audit-dashboard" / "package.json"
    return ler_json(pacote).get("version", "desconhecida") if pacote.exists() else "desconhecida"


# ---------------------------------------------------------------- lacunas (US5)

def lacunas(por_pilha, do_grupo):
    """Pilhas sem medida, com o que falta; primeiro as que têm mais repositórios de código real."""
    itens = []
    for p, v in por_pilha.items():
        if v["estado"] != "sem-medida":
            continue
        reais = sum(1 for reg in do_grupo.values() if p in reg["pilhas"] and reg["origem"] == "real")
        if v["repositorios"] == 0:
            falta = "repositórios desta pilha no conjunto, com gabarito de fonte pública"
        elif "gabarito" in v["motivo"]:
            falta = "gabarito (falhas conhecidas com fonte) para algum repositório desta pilha"
        else:
            falta = "medida completa (rodar a auditoria no commit fixado) dos repositórios com gabarito"
        itens.append({"pilha": p, "falta": falta, "repositorios": v["repositorios"], "reais": reais})
    itens.sort(key=lambda x: (-x["reais"], -x["repositorios"], x["pilha"]))
    for i, x in enumerate(itens, 1):
        x["prioridade"] = i
    return itens


# ---------------------------------------------------------------- reservado (US3)

def caminho_consultas(cal=CAL):
    return cal / "reservado" / "consultas.json"


def registrar_consulta(data, versao, marco, motivo, medicao, cal=CAL):
    if not marco:
        raise ErroDeDados("medir o reservado exige --marco (FR-008)")
    if not str(motivo or "").strip():
        raise ErroDeDados("medir o reservado exige --motivo (FR-008)")
    caminho = caminho_consultas(cal)
    d = ler_json(caminho) if caminho.exists() else {"_comentario": "Registro só-acrescenta: linhas existentes nunca são editadas nem apagadas.", "consultas": []}
    d["consultas"].append({"data": data, "versao_sentinel": versao, "marco": marco, "motivo": motivo, "medicao": medicao})
    gravar_json(caminho, d)


def consultas_por_versao(cal=CAL, versao=None):
    caminho = caminho_consultas(cal)
    lista = ler_json(caminho)["consultas"] if caminho.exists() else []
    contagem = {}
    for c in lista:
        contagem[c["versao_sentinel"]] = contagem.get(c["versao_sentinel"], 0) + 1
    return {versao: contagem.get(versao, 0)} if versao else dict(sorted(contagem.items()))


def estado_reservado(cal=CAL):
    """'ok' ou 'reservado insuficiente' (sem repositório com gabarito de fonte pública)."""
    grupos = carregar_conjuntos(cal)
    if not grupos["reservado"]:
        return "reservado insuficiente", "nenhum repositório no grupo reservado"
    gab = ler_gabaritos("reservado", cal)
    com_gabarito = [r for r in grupos["reservado"] if gab.get(r, {}).get("falhas")]
    if not com_gabarito:
        return "reservado insuficiente", "nenhum repositório reservado tem gabarito de fonte pública"
    return "ok", f"{len(com_gabarito)} repositório(s) reservado(s) com gabarito"


def promover(repo, motivo, data, cal=CAL, estado_json=None):
    """Reservado → treino: ato explícito e irreversível (FR-007)."""
    if not str(motivo).strip():
        raise ErroDeDados("promover exige --motivo")
    conj_path = cal / "conjuntos.json"
    c = ler_json(conj_path)
    res = c.get("reservado", {})
    if repo not in res.get("repositorios_fixos", []):
        raise ErroDeDados(f"{repo} não está no reservado")
    res["repositorios_fixos"].remove(repo)
    res.setdefault("promovidos", []).append({"repo": repo, "data": data, "motivo": motivo})
    c["treino"]["repositorios_fixos"].append(repo)
    conj_path.write_text(json.dumps(c, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    rp = cal / "repositorios.json"
    regs = ler_json(rp)
    for r in regs["repositorios"]:
        if r["repo"] == repo:
            r["grupo"] = "treino"
            r.setdefault("historico", []).append({"data": data, "motivo": motivo, "antes": "reservado", "depois": "treino"})
    gravar_json(rp, regs)
    caminho = caminho_consultas(cal)
    d = ler_json(caminho) if caminho.exists() else {"consultas": []}
    d.setdefault("promocoes", []).append({"data": data, "repo": repo, "motivo": motivo})
    gravar_json(caminho, d)
    estado = pathlib.Path(estado_json) if estado_json else RAIZ / "docs" / "evolucao" / "estado.json"
    if estado.exists():
        e = ler_json(estado)
        e["conjuntosSha256"] = hashlib.sha256(conj_path.read_bytes()).hexdigest()
        estado.write_text(json.dumps(e, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def ja_promovido(repo, cal=CAL):
    c = ler_json(cal / "conjuntos.json")
    return any(p["repo"] == repo for p in c.get("reservado", {}).get("promovidos", []))


# ---------------------------------------------------------------- comparar (US2)

def sha256_arquivo(caminho):
    return hashlib.sha256(pathlib.Path(caminho).read_bytes()).hexdigest()


def validar_proposta(p):
    erros = [f"falta `{k}`" for k in ("id", "linha_de_base", "semente", "criterios") if k not in p]
    cr = p.get("criterios", {})
    for k in ("metrica", "ganho_minimo", "alarme_falso_max_aumento"):
        if k not in cr:
            erros.append(f"falta `criterios.{k}`")
    for k in ("ganho_minimo", "alarme_falso_max_aumento", "tolerancia_categoria"):
        if k in cr and (not isinstance(cr[k], (int, float)) or cr[k] < 0):
            erros.append(f"`criterios.{k}` precisa ser número ≥ 0")
    t = cr.get("tempo_max_aumento_pct")
    if t is not None and (not isinstance(t, (int, float)) or t < 0):
        erros.append("`criterios.tempo_max_aumento_pct` precisa ser número ≥ 0 ou null")
    return erros


def diferencas(antes, depois):
    out = []
    if antes.get("conjunto") != depois.get("conjunto"):
        out.append(f"conjunto: {antes.get('conjunto')} × {depois.get('conjunto')}")
    ra, rd = antes.get("repositorios", {}), depois.get("repositorios", {})
    for r in sorted(set(ra) | set(rd)):
        if ra.get(r) != rd.get(r):
            out.append(f"commit de {r}: {str(ra.get(r))[:12]} × {str(rd.get(r))[:12]}")
    fa, fd = antes.get("versoes_ferramentas", {}), depois.get("versoes_ferramentas", {})
    for f in sorted(set(fa) | set(fd)):
        if fa.get(f) != fd.get(f):
            out.append(f"versão de {f}: {fa.get(f)} × {fd.get(f)}")
    return out


def _registrou(medicao, sha):
    """A medição guarda o hash da proposta vigente (texto) ou das propostas vigentes (lista)."""
    v = medicao.get("proposta_sha256")
    return v == sha or (isinstance(v, list) and sha in v)


def comparar(proposta_path, antes, depois):
    proposta = ler_json(proposta_path)
    sha = sha256_arquivo(proposta_path)
    base = {"proposta": proposta.get("id"), "proposta_sha256": sha, "antes": antes.get("id"), "depois": depois.get("id"),
            "ganho": None, "criterios": [], "pos_medida": False, "recusado": False, "motivo": None}

    def recusa(motivo):
        return dict(base, recusado=True, resultado="inconclusivo", motivo=motivo)

    erros = validar_proposta(proposta)
    if erros:
        return recusa("proposta inválida: " + "; ".join(erros))
    if antes.get("id") != proposta["linha_de_base"]:
        return recusa(f"a proposta cita a linha de base '{proposta['linha_de_base']}', mas o 'antes' é '{antes.get('id')}'")
    dif = diferencas(antes, depois)
    if dif:
        return recusa("entradas incomparáveis além da mudança: " + "; ".join(dif))
    cr = proposta["criterios"]
    metrica = cr["metrica"]
    ca, cd = (antes.get("casos") or {}).get(metrica), (depois.get("casos") or {}).get(metrica)
    if not ca or not cd or set(ca) != set(cd):
        return recusa(f"a métrica '{metrica}' não tem os mesmos casos nas duas medições")
    chaves = sorted(ca)
    ganho = bootstrap_pareado([ca[k] for k in chaves], [cd[k] for k in chaves], proposta["semente"])
    base["ganho"] = ganho
    base["pos_medida"] = not (_registrou(antes, sha) and _registrou(depois, sha))
    criterios = []
    pequena = amostra_pequena(len(chaves))
    criterios.append({"nome": "ganho_minimo", "ok": ganho["valor"] >= cr["ganho_minimo"] and ganho["ic95"][0] > 0 and not pequena,
                      "valor": ganho["valor"], "ic95": ganho["ic95"], "amostra_pequena": pequena})
    fa = (antes["categorias"].get(metrica) or {}).get("taxa_alarme_falso")
    fd = (depois["categorias"].get(metrica) or {}).get("taxa_alarme_falso")
    if fa and fd and fa["valor"] is not None and fd["valor"] is not None:
        aumento = round(fd["valor"] - fa["valor"], 4)
        criterios.append({"nome": "alarme_falso", "ok": aumento <= cr["alarme_falso_max_aumento"], "valor": aumento})
    else:
        criterios.append({"nome": "alarme_falso", "ok": None, "valor": None, "nota": "alarme falso sem medida nesta categoria"})
    ta, td = antes["tempo"]["agregado_s"], depois["tempo"]["agregado_s"]
    pct = round(100 * (td - ta) / ta, 1) if ta else None
    limite = cr.get("tempo_max_aumento_pct")
    criterios.append({"nome": "tempo", "valor": pct, "limite": limite,
                      "ok": True if limite is None or pct is None else pct <= limite,
                      "destaque": limite is None and pct is not None and pct > 0})
    tol = cr.get("tolerancia_categoria", TOLERANCIA_PADRAO)
    pioras = []
    for cat in sorted(set(antes["categorias"]) & set(depois["categorias"])):
        va, vd = antes["categorias"][cat]["taxa_acerto"]["valor"], depois["categorias"][cat]["taxa_acerto"]["valor"]
        if va is not None and vd is not None and va - vd > tol:
            pioras.append(f"{cat}: {va:.3f} → {vd:.3f}")
    criterios.append({"nome": "tolerancia_categoria", "ok": not pioras, "valor": pioras, "limite": tol})
    base["criterios"] = criterios
    violou = [c for c in criterios if c["ok"] is False and c["nome"] in ("alarme_falso", "tempo", "tolerancia_categoria")]
    if pioras or violou or ganho["ic95"][1] < 0 or (ganho["ic95"][0] > 0 and ganho["valor"] < cr["ganho_minimo"] and not pequena):
        resultado = "sai"
    elif all(c["ok"] is True for c in criterios) and not base["pos_medida"]:
        resultado = "fica"
    else:
        resultado = "inconclusivo"
    base["resultado"] = resultado
    if base["pos_medida"]:
        base["motivo"] = "critérios sem hash na medição ou alterados depois dela (pós-medida): nunca 'fica'"
    return base


# ---------------------------------------------------------------- amostra e revisão (US4)

VEREDITOS = {"VP", "FP", "?"}


def _normaliza_veredito(v):
    v = v.strip().strip("*`").upper()
    return "?" if v in ("D", "DUVIDOSO", "DÚVIDA") else v


def ler_revisao(caminho):
    """Linhas da tabela de revisao-humana.md: (rodada, repo, regra, local, agente, humano); mesmo formato de concordancia-revisao.py."""
    out = []
    for linha in pathlib.Path(caminho).read_text(encoding="utf-8").splitlines():
        if not linha.startswith("| 20"):
            continue
        c = [x.strip() for x in linha.strip().strip("|").split("|")]
        if len(c) < 6:
            continue
        out.append({"rodada": c[0], "repo": c[1], "regra": c[2], "local": c[3],
                    "agente": _normaliza_veredito(c[4]), "humano": _normaliza_veredito(c[5])})
    return out


def regra_da_celula(celula):
    m = re.search(r"`([^`]+)`", celula)
    return m.group(1) if m else celula.split(" (")[0].strip()


def revisao(linhas, minimo=AMOSTRA_MINIMA):
    preenchidas = [l for l in linhas if l["humano"] in VEREDITOS]
    por_regra = {}
    for l in linhas:
        r = por_regra.setdefault(regra_da_celula(l["regra"]), {"vp": 0, "fp": 0, "duvida": 0, "pendentes": 0})
        if l["humano"] == "VP":
            r["vp"] += 1
        elif l["humano"] == "FP":
            r["fp"] += 1
        elif l["humano"] == "?":
            r["duvida"] += 1
        else:
            r["pendentes"] += 1
    regras = {}
    for nome, r in sorted(por_regra.items()):
        julgados = r["vp"] + r["fp"]
        regras[nome] = dict(r, precisao=taxa(r["vp"], julgados),
                            evidencia="sem evidência" if julgados < minimo else "ok")
    iguais = [l for l in preenchidas if l["agente"] == l["humano"]]
    divergentes = [{"repo": l["repo"], "regra": regra_da_celula(l["regra"]), "local": l["local"], "agente": l["agente"],
                    "humano": l["humano"]} for l in preenchidas if l["agente"] != l["humano"]]
    return {"total": len(linhas), "preenchidas": len(preenchidas), "pendentes": len(linhas) - len(preenchidas),
            "regras": regras, "repositorios_revisados": len({l["repo"] for l in preenchidas}),
            "concordancia": taxa(len(iguais), len(preenchidas)), "divergentes": divergentes}


def ler_achados_de(pasta):
    """repo -> achados (medidas no formato de medir-volta.py, com a lista `achados`)."""
    return {repo: m.get("achados") or [] for repo, m in ler_medidas(pasta).items()}


def amostra(codigo_real, achados_por_repo, n, semente):
    """Sorteio reproduzível: primeiro um achado por regra (das regras com mais achados), depois o resto ao acaso."""
    rnd = random.Random(semente)
    candidatos = []
    for repo in sorted(achados_por_repo):
        if repo not in codigo_real:
            continue
        for a in achados_por_repo[repo]:
            candidatos.append(dict(a, repo=repo, commit=codigo_real[repo].get("commit")))
    candidatos.sort(key=lambda a: (a["repo"], str(a.get("arquivo")), a.get("linha") or 0, str(a.get("regra"))))
    por_regra = {}
    for a in candidatos:
        por_regra.setdefault(str(a.get("regra")), []).append(a)
    ordem = sorted(por_regra, key=lambda r: (-len(por_regra[r]), r))
    escolhidos, usados = [], set()
    for r in ordem:
        if len(escolhidos) >= n:
            break
        a = rnd.choice(por_regra[r])
        escolhidos.append(a)
        usados.add(id(a))
    resto = [a for a in candidatos if id(a) not in usados]
    rnd.shuffle(resto)
    escolhidos += resto[: max(0, n - len(escolhidos))]
    return escolhidos


def linhas_amostra(escolhidos, rodada, cego):
    linhas = []
    for a in escolhidos:
        arquivo, linha = a.get("arquivo"), a.get("linha")
        url = f"https://github.com/{a['repo']}/blob/{a.get('commit') or 'HEAD'}/{arquivo}" + (f"#L{linha}" if linha else "")
        local = f"[{pathlib.PurePosixPath(str(arquivo)).name}:{linha}]({url})"
        sev = f" ({a['sev']})" if a.get("sev") else ""
        agente = "" if cego else (a.get("veredito_agente") or "")
        linhas.append(f"| {rodada} | {a['repo']} | `{a.get('regra')}`{sev} | {local} | {agente} | | |")
    return linhas


# ---------------------------------------------------------------- linha de comando

def _hoje():
    return datetime.datetime.now(datetime.timezone.utc).date().isoformat()


def cmd_relatorio(a):
    repositorios = carregar_repositorios(a.cal)
    if a.conjunto == "reservado":
        if not a.marco or not str(a.motivo or "").strip():
            print("ERRO: medir o reservado exige --marco e --motivo (FR-008).")
            return 2
        situacao, motivo = estado_reservado(a.cal)
        if situacao != "ok":
            print(f"{situacao}: {motivo}. Nenhuma medição do reservado foi feita.")
            return 3
    limites = carregar_limites(a.cal)
    if "linha-de-base" in (a.rotulo or "") + (a.marco or "") and not limites_fixados(limites):
        print("ERRO: a linha de base só é gravada depois que o João fixar os limites de tempo e memória "
              "em audit-rules/calibracao/limites.json (FR-018).")
        return 1
    benchmark = ler_benchmark(a.benchmark) if a.benchmark else None
    precisao = None
    if a.precisao:
        r = revisao(ler_revisao(a.precisao))
        precisao = {"total": r["total"], "preenchidas": r["preenchidas"], "pendentes": r["pendentes"],
                    "concordancia": r["concordancia"]}
    m = montar_medicao(a.conjunto, ler_medidas(a.medidas), ler_gabaritos(a.conjunto, a.cal), repositorios,
                       a.data or _hoje(), a.versao or versao_sentinel(), benchmark, a.marco, a.rotulo, precisao, limites)
    saida = pathlib.Path(a.saida)
    gravar_json(saida / f"{m['id']}.json", m)
    (saida / f"{m['id']}.md").write_text(markdown_medicao(m), encoding="utf-8")
    if a.conjunto == "reservado":
        registrar_consulta(m["data"], m["versao_sentinel"], a.marco, a.motivo, m["id"], a.cal)
    print(f"Medição {m['id']} gravada em {saida}: detecção geral {_fmt_taxa(m['geral']['taxa_acerto'])}; "
          f"{sum(1 for v in m['por_pilha'].values() if v['estado'] == 'medida')} de {len(ESCOPO)} pilhas medidas.")
    return 0


def cmd_comparar(a):
    v = comparar(a.proposta, ler_json(a.antes), ler_json(a.depois))
    saida = a.saida or SAIDA_PADRAO / "vereditos" / f"{v['proposta'] or pathlib.Path(a.proposta).stem}.json"
    gravar_json(saida, v)
    ganho = v.get("ganho") or {}
    print(f"Veredito: {v['resultado']}" + (" (recusado)" if v["recusado"] else "") +
          (f"; ganho {ganho.get('valor')} IC 95% {ganho.get('ic95')}" if ganho else "") +
          (f"; {v['motivo']}" if v.get("motivo") else ""))
    return 0 if v["resultado"] == "fica" else 1 if v["resultado"] == "sai" else 3


def cmd_reservado(a):
    if a.acao == "consultas":
        for versao, total in consultas_por_versao(a.cal, a.versao).items():
            print(f"{versao}: {total} consulta(s)")
        situacao, motivo = estado_reservado(a.cal)
        print(f"Estado do reservado: {situacao} ({motivo})")
        return 0
    if not a.repo:
        print("ERRO: informe o repositório a promover.")
        return 2
    if not a.sim:
        resposta = input(f"Promover {a.repo} do reservado para treino é irreversível. Digite 'sim' para confirmar: ")
        if resposta.strip().lower() != "sim":
            print("Nada foi alterado.")
            return 1
    promover(a.repo, a.motivo or "", a.data or _hoje(), a.cal)
    print(f"{a.repo} promovido para treino; nunca mais conta como reservado.")
    return 0


def cmd_amostra(a):
    lista = ler_json(a.codigo_real)
    if not lista.get("aprovado"):
        print("ERRO: a lista de código real ainda não foi aprovada pelo João (campo `aprovado`); nenhuma amostra foi gerada.")
        return 1
    grupos = carregar_conjuntos(a.cal)
    em_conjunto = sorted(r["repo"] for r in lista["repositorios"] if any(r["repo"] in g for g in grupos.values()))
    if em_conjunto:
        print("ERRO: repositório de código real também está em um conjunto de medição: " + ", ".join(em_conjunto))
        return 1
    cr = {r["repo"]: r for r in lista["repositorios"]}
    escolhidos = amostra(cr, ler_achados_de(a.achados), a.n, a.semente)
    rodada = (a.data or _hoje()) + " (amostra)"
    cab = ["| Rodada | Repositório | Regra | Local | Veredito do agente | Veredito humano | Nota |", "|---|---|---|---|---|---|---|"]
    pathlib.Path(a.saida).write_text("\n".join(cab + linhas_amostra(escolhidos, rodada, a.cego)) + "\n", encoding="utf-8")
    print(f"{len(escolhidos)} achado(s) de {len({x['repo'] for x in escolhidos})} repositório(s) em {a.saida}" +
          (" (sem a coluna do agente)" if a.cego else ""))
    return 0


def cmd_revisao(a):
    r = revisao(ler_revisao(a.arquivo), a.minimo_amostra)
    print(f"Linhas: {r['total']} | revisadas pela pessoa: {r['preenchidas']} em {r['repositorios_revisados']} repositório(s) | pendentes: {r['pendentes']}")
    for nome, v in r["regras"].items():
        if v["vp"] + v["fp"]:
            print(f"  {nome}: precisão {_fmt_taxa(v['precisao'])} [{v['evidencia']}]; pendentes {v['pendentes']}")
    if not r["preenchidas"]:
        print("Concordância: não calculável (nenhum veredito humano preenchido).")
        return 0
    print(f"Concordância agente × pessoa: {_fmt_taxa(r['concordancia'])}")
    for d in r["divergentes"]:
        print(f"  diverge: {d['repo']} {d['regra']} — agente {d['agente']}, pessoa {d['humano']}")
    return 1 if r["concordancia"]["valor"] < CONCORDANCIA_MINIMA else 0


def cmd_lacunas(a):
    m = ler_json(a.medicao)
    if not m.get("lacunas"):
        print("Nenhuma lacuna: todas as pilhas do escopo têm medida.")
        return 0
    for x in m["lacunas"]:
        print(f"{x['prioridade']}. {x['pilha']}: falta {x['falta']} ({x['reais']} repositório(s) de código real)")
    return 0


def cmd_medida(a):
    pasta = pathlib.Path(a.pasta)
    resumo = ler_resumo((pasta / "resumo.md").read_text(encoding="utf-8")) if (pasta / "resumo.md").exists() else {}
    achados = ler_json(pasta / "achados.json") if (pasta / "achados.json").exists() else []
    m = medida_da_auditoria(ler_json(pasta / "auditoria.json"), achados, resumo, a.repo)
    gravar_json(pasta / "medida.json", m)
    print(f"medida de {m['repo']}: {'completa' if m['completa'] else 'incompleta (' + str(m['motivo_incompleta']) + ')'}, {m['total']} achados")
    return 0


def analisador():
    ap = argparse.ArgumentParser(prog="medicao.py", description=__doc__.splitlines()[0])
    ap.add_argument("--cal", type=pathlib.Path, default=CAL, help=argparse.SUPPRESS)
    sub = ap.add_subparsers(dest="comando", required=True)
    r = sub.add_parser("relatorio")
    r.add_argument("--conjunto", required=True, choices=GRUPOS); r.add_argument("--medidas", required=True)
    r.add_argument("--marco"); r.add_argument("--motivo"); r.add_argument("--saida", default=str(SAIDA_PADRAO))
    r.add_argument("--benchmark"); r.add_argument("--precisao"); r.add_argument("--data"); r.add_argument("--rotulo")
    r.add_argument("--versao", help=argparse.SUPPRESS)
    c = sub.add_parser("comparar")
    c.add_argument("--proposta", required=True); c.add_argument("--antes", required=True); c.add_argument("--depois", required=True)
    c.add_argument("--saida")
    s = sub.add_parser("reservado")
    s.add_argument("acao", choices=["consultas", "promover"]); s.add_argument("repo", nargs="?")
    s.add_argument("--versao"); s.add_argument("--motivo"); s.add_argument("--sim", action="store_true"); s.add_argument("--data")
    m = sub.add_parser("amostra")
    m.add_argument("--codigo-real", required=True); m.add_argument("--achados", required=True)
    m.add_argument("--n", type=int, required=True); m.add_argument("--semente", type=int, required=True)
    m.add_argument("--saida", required=True); m.add_argument("--cego", action="store_true"); m.add_argument("--data")
    v = sub.add_parser("revisao")
    v.add_argument("--arquivo", required=True); v.add_argument("--minimo-amostra", type=int, default=AMOSTRA_MINIMA)
    l = sub.add_parser("lacunas"); l.add_argument("--medicao", required=True)
    d = sub.add_parser("medida"); d.add_argument("--pasta", required=True); d.add_argument("--repo", required=True)
    return ap


def main(argv=None):
    try:
        a = analisador().parse_args(argv)
    except SystemExit as e:
        return 2 if e.code else 0
    funcoes = {"relatorio": cmd_relatorio, "comparar": cmd_comparar, "reservado": cmd_reservado,
               "amostra": cmd_amostra, "revisao": cmd_revisao, "lacunas": cmd_lacunas, "medida": cmd_medida}
    try:
        return funcoes[a.comando](a)
    except ErroDeDados as erro:
        print(f"ERRO: {erro}")
        return 1
    except (FileNotFoundError, json.JSONDecodeError) as erro:
        print(f"ERRO de entrada: {erro}")
        return 2


if __name__ == "__main__":
    sys.exit(main())
