#!/usr/bin/env python3
"""Hook de leitura direcionada do Claude Code: arquivo grande não se lê inteiro.

Subcomandos (registrados em .claude/settings.json):
    leitura_grande.py pre     PreToolUse de Read e Bash: libera ou nega a leitura
    leitura_grande.py pos     PostToolUse de Read, Bash e Grep: registra o tamanho do que voltou ao modelo
    leitura_grande.py fim     SessionEnd: soma os tokens da transcrição da sessão
    leitura_grande.py resumo [--de AAAA-MM-DD] [--ate AAAA-MM-DD]   relatório da economia (para pessoas)

A configuração fica em leitura_grande.json, ao lado deste arquivo. No modo "observar" o hook nunca nega:
só registra o que teria negado. No modo "bloquear" ele nega de verdade.
Qualquer erro do hook libera a leitura (código 0, sem saída): o hook nunca trava uma sessão.
Só biblioteca padrão.
"""
from __future__ import annotations

import argparse
import fnmatch
import json
import os
import re
import shlex
import statistics
import sys
from collections import Counter, defaultdict
from datetime import datetime, timezone
from pathlib import Path

CONFIG_PADRAO = {
    "modo": "observar",
    "limite_linhas": 350,
    "max_linhas_trecho": 200,
    "pasta_registro": ".claude/leituras",
    "proibidos": [],
    "leitura_inteira": ["CLAUDE.md", "*/CLAUDE.md", ".claude/agents/*.md", "*/SKILL.md"],
    "nao_texto": [".png", ".jpg", ".jpeg", ".gif", ".webp", ".bmp", ".ico", ".pdf", ".ipynb"],
    "dicas": {},
}
LEITORES = {"cat", "bat", "batcat", "nl", "more", "less", "tac"}
SEPARADORES = {";", "&&", "||", "&", "\n"}
REDIRECIONAMENTOS = {">", ">>", "&>", ">|"}
LIMITE_COMANDO_REGISTRO = 120


# ---------------------------------------------------------------- configuração e caminhos

def raiz_do_projeto(evento: dict) -> Path:
    return Path(os.environ.get("CLAUDE_PROJECT_DIR") or evento.get("cwd") or os.getcwd())


def carregar_config(pasta_hook: Path) -> dict:
    config = dict(CONFIG_PADRAO)
    arquivo = pasta_hook / "leitura_grande.json"
    if arquivo.exists():
        config.update(json.loads(arquivo.read_text(encoding="utf-8")))
    return config


def relativo(caminho: Path, raiz: Path) -> str:
    try:
        return caminho.resolve().relative_to(raiz.resolve()).as_posix()
    except ValueError:
        return caminho.as_posix()


def casa(rel: str, padroes) -> bool:
    nome = rel.rsplit("/", 1)[-1]
    return any(fnmatch.fnmatchcase(rel, p) or fnmatch.fnmatchcase(nome, p) or fnmatch.fnmatchcase(rel, "*/" + p)
               for p in padroes)


def contar_linhas(caminho: Path) -> int | None:
    """Linhas do arquivo, ou None se não for um arquivo que dá para ler."""
    if not caminho.is_file():
        return None
    linhas, ultimo = 0, b""
    with open(caminho, "rb") as arquivo:
        for bloco in iter(lambda: arquivo.read(1 << 20), b""):
            linhas += bloco.count(b"\n")
            ultimo = bloco[-1:]
    return linhas + (1 if ultimo and ultimo != b"\n" else 0)


def dica_para(rel: str, config: dict) -> str:
    for padrao, dica in config.get("dicas", {}).items():
        if casa(rel, [padrao]):
            return " " + dica
    return ""


# ---------------------------------------------------------------- decisão

class Decisao:
    def __init__(self, negar: bool = False, motivo: str = "", caminho: str = "", linhas: int | None = None,
                 nao_analisado: bool = False):
        self.negar, self.motivo, self.caminho, self.linhas, self.nao_analisado = negar, motivo, caminho, linhas, nao_analisado


LIBERA = Decisao()


def mensagem_grande(rel: str, linhas: int, config: dict) -> str:
    return (f"{rel} tem {linhas} linhas (limite {config['limite_linhas']}). Ache o trecho com o Grep e leia com offset "
            f"e limit (até {config['max_linhas_trecho']} linhas). Veja .claude/skills/leitura-direcionada/SKILL.md."
            + dica_para(rel, config))


def mensagem_proibido(rel: str) -> str:
    return f"{rel} está na lista de caminhos que não se leem neste repositório (gerado ou proibido pela regra do papel)."


def decidir_arquivo(caminho: Path, raiz: Path, janela: float, config: dict) -> Decisao:
    """Decide uma leitura de `janela` linhas (inf = arquivo inteiro) de um arquivo."""
    rel = relativo(caminho, raiz)
    if casa(rel, config["proibidos"]):
        return Decisao(True, mensagem_proibido(rel), rel)
    if caminho.suffix.lower() in config["nao_texto"] or casa(rel, config["leitura_inteira"]):
        return LIBERA
    if janela <= config["max_linhas_trecho"]:
        return LIBERA
    linhas = contar_linhas(caminho)
    if linhas is None or min(janela, linhas) <= config["limite_linhas"] or linhas <= config["limite_linhas"]:
        return LIBERA
    return Decisao(True, mensagem_grande(rel, linhas, config), rel, linhas)


def decidir_read(entrada: dict, raiz: Path, config: dict) -> Decisao:
    arquivo = entrada.get("file_path")
    if not arquivo:
        return LIBERA
    caminho = Path(arquivo) if os.path.isabs(arquivo) else raiz / arquivo
    limite = entrada.get("limit")
    janela = float(limite) if isinstance(limite, (int, float)) and limite > 0 else float("inf")
    offset = entrada.get("offset")
    if janela == float("inf") and isinstance(offset, int) and offset > 1:
        linhas = contar_linhas(caminho)
        if linhas is not None:
            janela = max(linhas - offset + 1, 0)
    return decidir_arquivo(caminho, raiz, janela, config)


def _numero(texto: str) -> int | None:
    return int(texto) if re.fullmatch(r"\d+", texto) else None


def _janela_head_tail(nome: str, args: list[str]) -> tuple[float, list[str]]:
    """Linhas que head/tail vão mostrar e os arquivos citados. tail -n +K é tratado à parte (do K ao fim)."""
    janela: float = 10.0
    arquivos, i = [], 0
    while i < len(args):
        a = args[i]
        valor = None
        if a in ("-n", "--lines") and i + 1 < len(args):
            valor, i = args[i + 1], i + 1
        elif a.startswith("--lines="):
            valor = a.split("=", 1)[1]
        elif re.fullmatch(r"-n\+?\d+", a):
            valor = a[2:]
        elif re.fullmatch(r"-\d+", a):
            valor = a[1:]
        elif a.startswith("-"):
            pass
        else:
            arquivos.append(a)
        if valor is not None:
            if nome == "tail" and valor.startswith("+"):
                janela = float("inf") if valor[1:] in ("", "0", "1") else -float(valor[1:])
            else:
                janela = float(_numero(valor.lstrip("+")) or 10)
        i += 1
    return janela, arquivos


def _janela_sed(args: list[str]) -> tuple[float | None, list[str]]:
    """Só `sed -n 'A,Bp' arquivo` é analisado; o resto do sed (edição, substituição) é liberado."""
    if "-i" in args or any(a.startswith("-i") or a.startswith("--in-place") for a in args) or "-n" not in args:
        return None, []
    resto = [a for a in args if a != "-n"]
    if not resto:
        return None, []
    m = re.fullmatch(r"(\d+),(\d+|\$)p", resto[0])
    if not m:
        return None, []
    inicio = int(m.group(1))
    janela = float("inf") if m.group(2) == "$" else float(int(m.group(2)) - inicio + 1)
    return (janela if janela != float("inf") else -float(inicio)), resto[1:]


def _etapas(comando: str) -> list[list[list[str]]] | None:
    """Comando → lista de pipelines → lista de etapas → palavras. None quando não dá para separar com segurança."""
    if any(marca in comando for marca in ("$(", "`", "<<", "<(")):
        return None
    try:
        lexer = shlex.shlex(comando.replace("\n", " ; "), posix=True, punctuation_chars=";&|<>")
        lexer.whitespace_split = True
        palavras = list(lexer)
    except ValueError:
        return None
    pipelines, etapas, atual = [], [], []
    for p in palavras:
        if p in SEPARADORES:
            etapas.append(atual); pipelines.append(etapas); etapas, atual = [], []
        elif p == "|":
            etapas.append(atual); atual = []
        else:
            atual.append(p)
    etapas.append(atual); pipelines.append(etapas)
    return [[e for e in pl if e] for pl in pipelines if any(pl)]


def _sem_variaveis(etapa: list[str]) -> list[str]:
    """Tira as atribuições do início (VAR=valor cmd ...)."""
    i = 0
    while i < len(etapa) and re.fullmatch(r"[A-Za-z_][A-Za-z0-9_]*=.*", etapa[i]):
        i += 1
    return etapa[i:]


def _sem_redirecionamentos(etapa: list[str]) -> tuple[list[str], bool]:
    """Palavras sem os redirecionamentos e seus alvos; True se a saída padrão vai para arquivo."""
    palavras, redirecionada, i = [], False, 0
    while i < len(etapa):
        p = etapa[i]
        if p in REDIRECIONAMENTOS or p in (">&", "<", "<&"):
            de_erro = bool(palavras) and palavras[-1] == "2"
            if de_erro:
                palavras.pop()
            if p in REDIRECIONAMENTOS and not de_erro:
                redirecionada = True
            i += 2
            continue
        palavras.append(p)
        i += 1
    return palavras, redirecionada


def decidir_bash(entrada: dict, raiz: Path, cwd: Path, config: dict) -> Decisao:
    comando = entrada.get("command") or ""
    pipelines = _etapas(comando)
    if pipelines is None:
        return Decisao(nao_analisado=True, motivo="comando que o hook não separa")
    for pipeline in pipelines:
        etapa, redirecionada = _sem_redirecionamentos(_sem_variaveis(pipeline[0]))
        if not etapa or len(pipeline) > 1 or redirecionada:
            continue  # saída filtrada por outro comando ou mandada para arquivo: não chega inteira ao modelo
        nome, args = os.path.basename(etapa[0]), etapa[1:]
        if nome in LEITORES:
            janela, arquivos = float("inf"), [a for a in args if not a.startswith("-")]
        elif nome in ("head", "tail"):
            janela, arquivos = _janela_head_tail(nome, args)
        elif nome == "sed":
            janela, arquivos = _janela_sed(args)
            if janela is None:
                continue
        else:
            continue
        for a in arquivos:
            caminho = Path(a) if os.path.isabs(a) else cwd / a
            linhas = contar_linhas(caminho)
            efetiva = janela
            if janela < 0 and linhas is not None:  # do início dado até o fim do arquivo
                efetiva = max(linhas + janela + 1, 0)
            decisao = decidir_arquivo(caminho, raiz, abs(efetiva) if efetiva < 0 else efetiva, config)
            if decisao.negar:
                return decisao
    return LIBERA


# ---------------------------------------------------------------- registro

def arquivo_de_registro(raiz: Path, config: dict, quando: datetime) -> Path:
    return raiz / config["pasta_registro"] / f"{quando:%Y-%m}.jsonl"


def registrar(raiz: Path, config: dict, linha: dict) -> None:
    agora = datetime.now(timezone.utc)
    linha = {"ts": agora.isoformat(timespec="seconds"), **linha}
    destino = arquivo_de_registro(raiz, config, agora)
    destino.parent.mkdir(parents=True, exist_ok=True)
    with open(destino, "a", encoding="utf-8") as arquivo:
        arquivo.write(json.dumps(linha, ensure_ascii=False) + "\n")


def alvo_da_ferramenta(ferramenta: str, entrada: dict) -> str:
    if ferramenta == "Read":
        return entrada.get("file_path", "")
    if ferramenta == "Grep":
        return f"{entrada.get('pattern', '')} em {entrada.get('path', '.')}"
    return nomes_dos_programas(entrada.get("command") or "")


def nomes_dos_programas(comando: str) -> str:
    """Só os nomes dos programas ("cat | grep"): o comando inteiro pode ter token ou senha e o registro vai para o git."""
    pipelines = _etapas(comando)
    if pipelines is None:
        return "(não analisado)"
    nomes = [" | ".join(os.path.basename(_sem_variaveis(e)[0]) if _sem_variaveis(e) else "?" for e in pl) for pl in pipelines]
    return " ; ".join(nomes)[:LIMITE_COMANDO_REGISTRO]


def tokens_da_transcricao(transcricao: Path) -> dict:
    """Soma o uso das respostas do modelo. Uma resposta pode ocupar várias linhas com o mesmo id: conta uma vez."""
    vistos: dict[str, dict] = {}
    for texto in transcricao.read_text(encoding="utf-8").splitlines():
        try:
            item = json.loads(texto)
        except ValueError:
            continue
        mensagem = item.get("message") if isinstance(item, dict) else None
        if not isinstance(mensagem, dict) or not isinstance(mensagem.get("usage"), dict):
            continue
        vistos[mensagem.get("id") or item.get("uuid") or str(len(vistos))] = mensagem["usage"]
    campos = ("input_tokens", "output_tokens", "cache_creation_input_tokens", "cache_read_input_tokens")
    total = {c: sum(int(u.get(c) or 0) for u in vistos.values()) for c in campos}
    total["respostas"] = len(vistos)
    return total


# ---------------------------------------------------------------- relatório

def ler_registros(pasta: Path, de: str | None, ate: str | None) -> list[dict]:
    linhas = []
    for arquivo in sorted(pasta.glob("*.jsonl")):
        for texto in arquivo.read_text(encoding="utf-8").splitlines():
            try:
                item = json.loads(texto)
            except ValueError:
                continue
            dia = str(item.get("ts", ""))[:10]
            if (de and dia < de) or (ate and dia > ate):
                continue
            linhas.append(item)
    return linhas


def resumir(registros: list[dict]) -> dict:
    usos = [r for r in registros if r.get("evento") == "uso"]
    decisoes = [r for r in registros if r.get("evento") == "decisao"]
    sessoes = [r for r in registros if r.get("evento") == "sessao"]
    caracteres = defaultdict(int)
    por_arquivo: Counter = Counter()
    leituras: Counter = Counter()
    for u in usos:
        caracteres[u.get("ferramenta", "?")] += int(u.get("caracteres") or 0)
        if u.get("ferramenta") == "Read":
            por_arquivo[u.get("alvo", "")] += int(u.get("caracteres") or 0)
            leituras[(u.get("sessao"), u.get("alvo"))] += 1
    totais = [sum(int(s.get("tokens", {}).get(c) or 0) for c in ("input_tokens", "output_tokens",
              "cache_creation_input_tokens", "cache_read_input_tokens")) for s in sessoes]
    contagem = Counter(d.get("decisao") for d in decisoes)
    return {
        "sessoes": len(sessoes),
        "tokens_mediana_por_sessao": statistics.median(totais) if totais else None,
        "tokens_total": sum(totais),
        "caracteres_por_ferramenta": dict(caracteres),
        "tokens_estimados_de_leitura": sum(caracteres.values()) // 4,
        "negadas": contagem.get("negado", 0),
        "teriam_sido_negadas": contagem.get("teria_negado", 0),
        "comandos_nao_analisados": contagem.get("nao_analisado", 0),
        "releituras": sum(n - 1 for n in leituras.values() if n > 1),
        "arquivos_mais_lidos": [{"arquivo": a, "caracteres": c} for a, c in por_arquivo.most_common(10)],
    }


def imprimir_resumo(resumo: dict) -> None:
    print(f"Sessões: {resumo['sessoes']}  tokens no total: {resumo['tokens_total']}  "
          f"mediana por sessão: {resumo['tokens_mediana_por_sessao']}")
    print("Caracteres devolvidos ao modelo: " + ", ".join(f"{k}={v}" for k, v in sorted(resumo["caracteres_por_ferramenta"].items()))
          + f" (cerca de {resumo['tokens_estimados_de_leitura']} tokens)")
    print(f"Negadas: {resumo['negadas']}  teriam sido negadas (modo observar): {resumo['teriam_sido_negadas']}  "
          f"comandos não analisados: {resumo['comandos_nao_analisados']}  releituras: {resumo['releituras']}")
    for item in resumo["arquivos_mais_lidos"]:
        print(f"- {item['arquivo']}: {item['caracteres']} caracteres")


# ---------------------------------------------------------------- entrada

def evento_pre(evento: dict, config: dict) -> str | None:
    """Devolve a saída JSON do hook (negação) ou None (libera)."""
    raiz = raiz_do_projeto(evento)
    ferramenta, entrada = evento.get("tool_name"), evento.get("tool_input") or {}
    if ferramenta == "Read":
        decisao = decidir_read(entrada, raiz, config)
    elif ferramenta == "Bash":
        decisao = decidir_bash(entrada, raiz, Path(evento.get("cwd") or raiz), config)
    else:
        return None
    sessao = evento.get("session_id")
    if decisao.nao_analisado:
        registrar(raiz, config, {"evento": "decisao", "sessao": sessao, "ferramenta": ferramenta, "decisao": "nao_analisado",
                                 "alvo": alvo_da_ferramenta(ferramenta, entrada)})
        return None
    if not decisao.negar:
        return None
    bloquear = config.get("modo") == "bloquear"
    registrar(raiz, config, {"evento": "decisao", "sessao": sessao, "ferramenta": ferramenta,
                             "decisao": "negado" if bloquear else "teria_negado", "alvo": decisao.caminho,
                             "linhas": decisao.linhas})
    if not bloquear:
        return None
    return json.dumps({"hookSpecificOutput": {"hookEventName": "PreToolUse", "permissionDecision": "deny",
                                              "permissionDecisionReason": decisao.motivo}}, ensure_ascii=False)


def evento_pos(evento: dict, config: dict) -> None:
    ferramenta = evento.get("tool_name", "")
    resposta = evento.get("tool_response")
    tamanho = len(resposta) if isinstance(resposta, str) else len(json.dumps(resposta, ensure_ascii=False))
    registrar(raiz_do_projeto(evento), config, {"evento": "uso", "sessao": evento.get("session_id"), "ferramenta": ferramenta,
                                                "alvo": alvo_da_ferramenta(ferramenta, evento.get("tool_input") or {}),
                                                "caracteres": tamanho})


def evento_fim(evento: dict, config: dict) -> None:
    transcricao = evento.get("transcript_path")
    tokens = tokens_da_transcricao(Path(transcricao)) if transcricao and Path(transcricao).is_file() else {}
    registrar(raiz_do_projeto(evento), config, {"evento": "sessao", "sessao": evento.get("session_id"),
                                                "motivo": evento.get("reason"), "tokens": tokens})


def main(argv: list[str] | None = None) -> int:
    pasta_hook = Path(__file__).resolve().parent
    p = argparse.ArgumentParser(prog="leitura_grande.py")
    p.add_argument("subcomando", choices=["pre", "pos", "fim", "resumo"])
    p.add_argument("--de"); p.add_argument("--ate"); p.add_argument("--json", action="store_true")
    p.add_argument("--raiz", type=Path, help="raiz do projeto (resumo)")
    args = p.parse_args(argv)
    if args.subcomando == "resumo":
        config = carregar_config(pasta_hook)
        raiz = args.raiz or pasta_hook.parent.parent
        resumo = resumir(ler_registros(raiz / config["pasta_registro"], args.de, args.ate))
        print(json.dumps(resumo, ensure_ascii=False, indent=2)) if args.json else imprimir_resumo(resumo)
        return 0
    config = dict(CONFIG_PADRAO)
    try:
        config = carregar_config(pasta_hook)
        evento = json.loads(sys.stdin.read() or "{}")
        if args.subcomando == "pre":
            saida = evento_pre(evento, config)
            if saida:
                print(saida)
        elif args.subcomando == "pos":
            evento_pos(evento, config)
        else:
            evento_fim(evento, config)
    except Exception as erro:  # o hook nunca trava a sessão
        try:
            registrar(Path(os.environ.get("CLAUDE_PROJECT_DIR") or os.getcwd()), config,
                      {"evento": "erro_do_hook", "subcomando": args.subcomando, "erro": repr(erro)[:300]})
        except Exception:
            pass
    return 0


if __name__ == "__main__":
    sys.exit(main())
