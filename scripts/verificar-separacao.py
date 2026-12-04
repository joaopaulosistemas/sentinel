#!/usr/bin/env python3
"""Confere que o ciclo respeita a separação treino x validação (audit-rules/calibracao/conjuntos.json).

Uso: verificar-separacao.py [--base <ref-git>]     (padrão: origin/main; sem git ou sem a ref, pula só a checagem 3)
     verificar-separacao.py --atualizar-hash          (grava em estado.json o hash atual de conjuntos.json, depois de editar os conjuntos)

Checagens (código de saída 1 se alguma falhar):
  1. nenhum repositório está ao mesmo tempo em treino (repositorios_fixos + descobertos.txt) e em validação;
  2. gabaritos de treino (gabaritos/*.json) não são de repositório de validação, e todo gabarito de validação
     (gabaritos/validacao/*.json) cita `fonte` em cada falha (gabarito de validação não se monta lendo o código);
  3. linhas ADICIONADAS em audit-rules/packs/** desde a base não citam repositório de validação pelo nome
     (regra escrita olhando validação);
  4. docs/evolucao/estado.json existe e o hash de conjuntos.json que ele registra é o atual;
  5. nenhum repositório está em dois grupos, contando o reservado (spec 003);
  6. gabarito de repositório reservado só existe em gabaritos/reservado/ e cita `fonte` em cada falha;
  7. o nome de repositório reservado só aparece nos arquivos permitidos (conjuntos, repositorios.json, gabaritos/reservado/,
     reservado/consultas.json e medições do reservado), e medição do reservado não traz as chaves achados, arquivo ou linha;
  8. reservado/consultas.json só cresce: as consultas que já existiam na base continuam iguais e na mesma ordem.

Reservado vazio ou sem gabarito não é falha: o estado "reservado insuficiente" sai como aviso.
"""
import hashlib, json, pathlib, re, subprocess, sys

RAIZ = pathlib.Path(__file__).resolve().parent.parent
CAL = RAIZ / "audit-rules" / "calibracao"


CHAVES_PROIBIDAS = ("achados", "arquivo", "linha")


def carregar():
    c = json.loads((CAL / "conjuntos.json").read_text(encoding="utf-8"))
    arq = CAL / "descobertos.txt"
    desc = [l.strip() for l in arq.read_text(encoding="utf-8").splitlines() if l.strip() and not l.startswith("#")] if arq.exists() else []
    treino = set(c["treino"]["repositorios_fixos"]) | set(desc)
    valid = set(c["validacao"]["repositorios_fixos"])
    return treino, valid


def carregar_reservado():
    c = json.loads((CAL / "conjuntos.json").read_text(encoding="utf-8"))
    return set(c.get("reservado", {}).get("repositorios_fixos", []))


def checar_sobreposicao(treino, valid):
    return [f"{r} está em treino e em validação" for r in sorted(treino & valid)]


def checar_gabaritos(valid):
    erros = []
    for g in sorted((CAL / "gabaritos").glob("*.json")):
        repo = json.loads(g.read_text(encoding="utf-8")).get("repo", "")
        if repo in valid:
            erros.append(f"{g.relative_to(RAIZ)}: gabarito de TREINO de um repositório de validação ({repo}); mova para gabaritos/validacao/ só se vier de fonte pública")
    for g in sorted((CAL / "gabaritos" / "validacao").glob("*.json")):
        d = json.loads(g.read_text(encoding="utf-8"))
        for i, f in enumerate(d.get("falhas") or []):
            if not str(f.get("fonte", "")).strip():
                erros.append(f"{g.relative_to(RAIZ)}: falha {i + 1} sem `fonte` (gabarito de validação precisa citar de onde veio)")
    return erros


def nomes_de(valid):
    # nome curto do repositório; ignora nomes genéricos que aparecem em qualquer regra
    curtos = {r.split("/")[-1].lower() for r in valid}
    return {n for n in curtos if n not in {"react-redux-realworld-example-app", "angular-realworld-example-app"}} | {"nodegoat", "dvja", "dvna"}


def checar_regras(valid, base):
    try:
        diff = subprocess.run(["git", "diff", "--unified=0", f"{base}...HEAD", "--", "audit-rules/packs"], cwd=RAIZ,
                              capture_output=True, text=True, check=True).stdout
    except (subprocess.CalledProcessError, FileNotFoundError):
        print(f"aviso: sem git ou sem a ref {base}; checagem 3 pulada")
        return []
    nomes = nomes_de(valid)
    erros, arq = [], ""
    for ln in diff.splitlines():
        if ln.startswith("+++ b/"):
            arq = ln[6:]
        elif ln.startswith("+") and not ln.startswith("+++"):
            baixo = ln.lower()
            for n in nomes:
                if re.search(rf"(?<![a-z0-9]){re.escape(n)}(?![a-z0-9])", baixo):
                    erros.append(f"{arq}: linha adicionada cita repositório de validação '{n}': {ln[1:80].strip()}")
    return erros


def checar_estado():
    p = RAIZ / "docs" / "evolucao" / "estado.json"
    if not p.exists():
        return ["docs/evolucao/estado.json não existe"]
    atual = hashlib.sha256((CAL / "conjuntos.json").read_bytes()).hexdigest()
    reg = json.loads(p.read_text(encoding="utf-8")).get("conjuntosSha256")
    if reg != atual:
        return [f"estado.json registra conjuntosSha256={str(reg)[:12]}…, mas conjuntos.json é {atual[:12]}…: atualize o estado junto com os conjuntos"]
    return []


def checar_grupos(treino, valid, reservado):
    erros = []
    for r in sorted(reservado & treino):
        erros.append(f"{r} está em reservado e em treino")
    for r in sorted(reservado & valid):
        erros.append(f"{r} está em reservado e em validação")
    return erros


def checar_gabaritos_reservado(reservado):
    erros = []
    for pasta in (CAL / "gabaritos", CAL / "gabaritos" / "validacao"):
        for g in sorted(pasta.glob("*.json")):
            if json.loads(g.read_text(encoding="utf-8")).get("repo", "") in reservado:
                erros.append(f"{g.relative_to(RAIZ)}: gabarito de repositório reservado fora de gabaritos/reservado/")
    for g in sorted((CAL / "gabaritos" / "reservado").glob("*.json")):
        d = json.loads(g.read_text(encoding="utf-8"))
        if "repo" not in d:
            continue  # LEIAME.json e afins
        if d["repo"] not in reservado:
            erros.append(f"{g.relative_to(RAIZ)}: {d['repo']} não está no grupo reservado de conjuntos.json")
        for i, f in enumerate(d.get("falhas") or []):
            if not str(f.get("fonte", "")).strip():
                erros.append(f"{g.relative_to(RAIZ)}: falha {i + 1} sem `fonte` (gabarito do reservado só de fonte pública)")
    return erros


def _permitido(rel):
    return (rel in ("audit-rules/calibracao/conjuntos.json", "audit-rules/calibracao/repositorios.json",
                    "audit-rules/calibracao/reservado/consultas.json", "docs/evolucao/estado.json")
            or rel.startswith("audit-rules/calibracao/gabaritos/reservado/")
            or (rel.startswith("docs/evolucao/medicao/") and "reservado" in rel))


def _arquivos_versionados():
    try:
        saida = subprocess.run(["git", "ls-files"], cwd=RAIZ, capture_output=True, text=True, check=True).stdout
        return [l for l in saida.splitlines() if l]
    except (subprocess.CalledProcessError, FileNotFoundError):
        return [str(p.relative_to(RAIZ)) for p in RAIZ.rglob("*") if p.is_file() and ".git" not in p.parts]


def _tem_chave_proibida(x):
    if isinstance(x, dict):
        return any(k in CHAVES_PROIBIDAS or _tem_chave_proibida(v) for k, v in x.items())
    if isinstance(x, list):
        return any(_tem_chave_proibida(v) for v in x)
    return False


def checar_nomes_reservados(reservado, arquivos=None):
    erros = []
    arquivos = _arquivos_versionados() if arquivos is None else arquivos
    for rel in sorted(arquivos):
        caminho = RAIZ / rel
        if not caminho.is_file() or caminho.stat().st_size > 5_000_000:
            continue
        try:
            texto = caminho.read_text(encoding="utf-8")
        except (UnicodeDecodeError, OSError):
            continue
        if rel.startswith("docs/evolucao/medicao/") and rel.endswith(".json"):
            try:
                d = json.loads(texto)
            except json.JSONDecodeError:
                d = None
            if isinstance(d, dict) and d.get("conjunto") == "reservado" and _tem_chave_proibida(d):
                erros.append(f"{rel}: medição do reservado com achados, arquivo ou linha (só contagens são permitidas)")
        if reservado and not _permitido(rel):
            for r in sorted(reservado):
                if r.lower() in texto.lower():
                    erros.append(f"{rel}: cita o repositório reservado {r} (só os arquivos de controle podem citá-lo)")
    return erros


def checar_consultas(base):
    caminho = "audit-rules/calibracao/reservado/consultas.json"
    atual_p = RAIZ / caminho
    try:
        antigo = subprocess.run(["git", "show", f"{base}:{caminho}"], cwd=RAIZ, capture_output=True, text=True, check=True).stdout
    except (subprocess.CalledProcessError, FileNotFoundError):
        return []  # sem git, sem a ref ou o arquivo nasce agora: nada a comparar
    antes = json.loads(antigo).get("consultas", [])
    if not atual_p.exists():
        return [f"{caminho} foi apagado (o registro de consultas só cresce)"]
    agora = json.loads(atual_p.read_text(encoding="utf-8")).get("consultas", [])
    if agora[: len(antes)] != antes:
        return [f"{caminho}: consulta existente editada ou removida em relação a {base} (o registro só cresce)"]
    return []


def estado_reservado(reservado):
    if not reservado:
        return "reservado insuficiente: nenhum repositório no grupo reservado"
    pasta = CAL / "gabaritos" / "reservado"
    com = {json.loads(g.read_text(encoding="utf-8")).get("repo") for g in pasta.glob("*.json")} if pasta.exists() else set()
    if not reservado & com:
        return "reservado insuficiente: nenhum repositório reservado tem gabarito de fonte pública"
    return None


def atualizar_hash():
    p = RAIZ / "docs" / "evolucao" / "estado.json"
    d = json.loads(p.read_text(encoding="utf-8"))
    d["conjuntosSha256"] = hashlib.sha256((CAL / "conjuntos.json").read_bytes()).hexdigest()
    p.write_text(json.dumps(d, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print("estado.json atualizado:", d["conjuntosSha256"][:12])
    return 0


def main():
    if "--atualizar-hash" in sys.argv:
        return atualizar_hash()
    base = sys.argv[sys.argv.index("--base") + 1] if "--base" in sys.argv else "origin/main"
    treino, valid = carregar()
    reservado = carregar_reservado()
    erros = (checar_sobreposicao(treino, valid) + checar_gabaritos(valid) + checar_regras(valid, base) + checar_estado()
             + checar_grupos(treino, valid, reservado) + checar_gabaritos_reservado(reservado)
             + checar_nomes_reservados(reservado) + checar_consultas(base))
    for e in erros:
        print("FALHA:", e)
    aviso = estado_reservado(reservado)
    if aviso:
        print("aviso:", aviso)
    print(f"treino={len(treino)} validação={len(valid)} reservado={len(reservado)} problemas={len(erros)}")
    return 1 if erros else 0


if __name__ == "__main__":
    sys.exit(main())
