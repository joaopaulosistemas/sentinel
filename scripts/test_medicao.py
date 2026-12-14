"""Testes da régua da spec 003 (scripts/medicao.py), com dados só de teste em scripts/fixtures/medicao/."""
import contextlib
import hashlib
import importlib.util
import io
import json
import pathlib
import shutil
import tempfile
import unittest

AQUI = pathlib.Path(__file__).resolve().parent
F = AQUI / "fixtures" / "medicao"
_spec = importlib.util.spec_from_file_location("medicao", AQUI / "medicao.py")
medicao = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(medicao)


def rodar(*args):
    saida = io.StringIO()
    with contextlib.redirect_stdout(saida):
        codigo = medicao.main(list(args))
    return codigo, saida.getvalue()


class ComCalibracaoTemporaria(unittest.TestCase):
    """Copia a calibração de teste para uma pasta temporária: os testes que escrevem não sujam as fixtures."""

    def setUp(self):
        self.tmp = pathlib.Path(tempfile.mkdtemp())
        self.cal = self.tmp / "cal"
        shutil.copytree(F / "cal", self.cal)

    def tearDown(self):
        shutil.rmtree(self.tmp)

    def relatorio(self, *extra, conjunto="treino"):
        return rodar("--cal", str(self.cal), "relatorio", "--conjunto", conjunto, "--medidas", str(F / "medidas"),
                     "--saida", str(self.tmp / "saida"), "--data", "2026-12-04", "--versao", "0.0.0-teste", *extra)


class TestEstatistica(unittest.TestCase):
    def test_wilson_igual_a_medir_volta(self):
        lo, hi = medicao.wilson(8, 10)
        self.assertAlmostEqual(lo, 0.4902, places=3)
        self.assertAlmostEqual(hi, 0.9433, places=3)
        self.assertEqual(medicao.wilson(0, 0), (0.0, 0.0))

    def test_taxa_sem_casos_nao_vira_zero(self):
        t = medicao.taxa(0, 0)
        self.assertIsNone(t["valor"])
        self.assertTrue(t["amostra_pequena"])

    def test_amostra_pequena_abaixo_de_20(self):
        self.assertTrue(medicao.taxa(19, 19)["amostra_pequena"])
        self.assertFalse(medicao.taxa(20, 20)["amostra_pequena"])

    def test_bootstrap_reproduzivel_e_com_sinal(self):
        antes, depois = [0] * 30, [1] * 10 + [0] * 20
        a = medicao.bootstrap_pareado(antes, depois, 7, 2000)
        b = medicao.bootstrap_pareado(antes, depois, 7, 2000)
        self.assertEqual(a, b)
        self.assertAlmostEqual(a["valor"], 1 / 3, places=3)
        self.assertGreater(a["ic95"][0], 0)

    def test_bootstrap_exige_pares(self):
        with self.assertRaises(medicao.ErroDeDados):
            medicao.bootstrap_pareado([1, 0], [1], 1)


class TestRepositorios(unittest.TestCase):
    def setUp(self):
        self.grupos = {"treino": {"a/b"}, "validacao": {"c/d"}, "reservado": set()}
        self.ok = [{"repo": "a/b", "grupo": "treino", "origem": "real", "pilhas": ["JAVA"], "commit": "a" * 40},
                   {"repo": "c/d", "grupo": "validacao", "origem": "proposital", "pilhas": ["SQL"], "commit": None}]

    def test_registros_validos(self):
        self.assertEqual(medicao.validar_repositorios(self.ok, self.grupos), [])

    def test_pilha_fora_do_escopo(self):
        self.ok[0]["pilhas"] = ["PYTHON"]
        self.assertTrue(any("fora do escopo" in e for e in medicao.validar_repositorios(self.ok, self.grupos)))

    def test_grupo_divergente_de_conjuntos(self):
        self.ok[0]["grupo"] = "validacao"
        self.assertTrue(any("conjuntos.json" in e for e in medicao.validar_repositorios(self.ok, self.grupos)))

    def test_repositorio_em_dois_grupos(self):
        self.grupos["validacao"].add("a/b")
        self.assertTrue(any("dois grupos" in e for e in medicao.validar_repositorios(self.ok, self.grupos)))

    def test_commit_invalido(self):
        self.ok[0]["commit"] = "main"
        self.assertTrue(any("40 caracteres" in e for e in medicao.validar_repositorios(self.ok, self.grupos)))

    def test_repositorios_reais_do_sentinel_coerentes(self):
        regs = medicao.ler_json(medicao.CAL / "repositorios.json")["repositorios"]
        self.assertEqual(medicao.validar_repositorios(regs, medicao.carregar_conjuntos()), [])
        self.assertTrue(all(r["commit"] for r in regs if r["grupo"] == "validacao"))


class TestRelatorio(ComCalibracaoTemporaria):
    def ler(self):
        return medicao.ler_json(self.tmp / "saida" / "20261204-treino.json")

    def test_relatorio_por_pilha_e_categoria(self):
        codigo, _ = self.relatorio()
        self.assertEqual(codigo, 0)
        m = self.ler()
        self.assertEqual(m["categorias"]["CWE-89"]["taxa_acerto"]["k"], 2)
        self.assertEqual(m["categorias"]["CWE-89"]["taxa_acerto"]["n"], 3)
        self.assertEqual(m["por_pilha"]["JAVA"]["estado"], "medida")
        self.assertEqual(m["por_pilha"]["QUARKUS"]["estado"], "sem-medida")
        self.assertIn("motivo", m["por_pilha"]["QUARKUS"])
        self.assertEqual(set(m["por_pilha"]), set(medicao.ESCOPO))

    def test_lacuna_sem_regra_nao_entra_na_conta(self):
        self.relatorio()
        self.assertNotIn("CWE-22", self.ler()["categorias"])

    def test_medida_incompleta_vira_pendencia_e_nao_zero(self):
        self.relatorio()
        m = self.ler()
        repos = [p["repo"] for p in m["pendencias"]]
        self.assertIn("ShiftLeftSecurity/tarpit-java", repos)
        self.assertTrue(any("tarpit-java" in x for x in m["nao_verificado"]))

    def test_medida_sem_campo_completa_e_incompleta(self):
        self.assertIn("formato anterior", medicao.motivo_incompleta({"repo": "x"}))

    def test_excluidos_gerado_e_terceiros(self):
        self.relatorio()
        self.assertEqual(self.ler()["excluidos"], {"codigo_gerado": 1, "terceiros": 1})

    def test_mesmas_entradas_mesmos_bytes(self):
        self.relatorio()
        a = (self.tmp / "saida" / "20261204-treino.json").read_bytes()
        self.relatorio()
        self.assertEqual(a, (self.tmp / "saida" / "20261204-treino.json").read_bytes())
        self.assertTrue(a.endswith(b"\n"))

    def test_markdown_termina_com_verificado(self):
        self.relatorio()
        md = (self.tmp / "saida" / "20261204-treino.md").read_text(encoding="utf-8")
        self.assertIn("## Verificado", md)
        self.assertIn("## NÃO verificado", md)
        self.assertIn("IC 95%", md)
        self.assertIn("| HCL-TECH-SOFTWARE/AltoroJ | 0123456789abcdef0123456789abcdef01234567 |", md)
        self.assertIn("Versão do Sentinel: 0.0.0-teste", md)

    def test_lacunas_priorizam_codigo_real(self):
        self.relatorio()
        lac = self.ler()["lacunas"]
        self.assertEqual(lac[0]["pilha"], "SPRING")
        codigo, saida = rodar("lacunas", "--medicao", str(self.tmp / "saida" / "20261204-treino.json"))
        self.assertEqual(codigo, 0)
        self.assertIn("1. SPRING", saida)

    def test_benchmark_entra_como_categoria_java(self):
        bench = {"conjunto": "validacao", "categorias": {"sqli": {"vuln": 2, "seguro": 2, "tp": 1, "fp": 1}},
                 "casos": {"BenchmarkTest01371": {"categoria": "sqli", "vulneravel": True, "detectado": True},
                           "BenchmarkTest01372": {"categoria": "sqli", "vulneravel": True, "detectado": False},
                           "BenchmarkTest01373": {"categoria": "sqli", "vulneravel": False, "detectado": True}}}
        caminho = self.tmp / "bench.json"
        caminho.write_text(json.dumps(bench), encoding="utf-8")
        self.relatorio("--benchmark", str(caminho))
        m = self.ler()
        self.assertEqual(m["categorias"]["owasp-sqli"]["taxa_alarme_falso"]["k"], 1)
        self.assertEqual(sorted(m["casos"]["owasp-sqli"]), ["BenchmarkTest01371", "BenchmarkTest01372"])
        self.assertIn("owasp-sqli", m["por_pilha"]["JAVA"]["categorias"])

    def test_linha_de_base_exige_limites_fixados(self):
        (self.cal / "limites.json").write_text(json.dumps({"tempo_max_s": None, "memoria_max_mb": None}), encoding="utf-8")
        codigo, saida = self.relatorio("--rotulo", "linha-de-base")
        self.assertEqual(codigo, 1)
        self.assertIn("limites", saida)

    def test_registrar_correcao_guarda_historico(self):
        caminho = self.tmp / "x.json"
        medicao.gravar_json(caminho, {"valor": 1})
        d = medicao.registrar_correcao(caminho, "valor", 2, "erro de digitação", "2026-12-04")
        self.assertEqual(d["valor"], 2)
        self.assertEqual(d["historico"][0]["antes"], 1)
        with self.assertRaises(medicao.ErroDeDados):
            medicao.registrar_correcao(caminho, "valor", 3, " ", "2026-12-04")


class TestReservado(ComCalibracaoTemporaria):
    def test_reservado_exige_marco_e_motivo(self):
        codigo, _ = self.relatorio(conjunto="reservado")
        self.assertEqual(codigo, 2)

    def test_reservado_so_guarda_contagens_e_registra_consulta(self):
        codigo, _ = self.relatorio("--marco", "marco-0-linha-de-base", "--motivo", "teste", conjunto="reservado")
        self.assertEqual(codigo, 0)
        m = medicao.ler_json(self.tmp / "saida" / "20261204-marco-marco-0-linha-de-base.json")
        self.assertNotIn("casos", m)
        medicao.conferir_sem_achados(m)
        consultas = medicao.consultas_por_versao(self.cal)
        self.assertEqual(consultas, {"0.0.0-teste": 1})

    def test_conferir_sem_achados_recusa_arquivo(self):
        with self.assertRaises(medicao.ErroDeDados):
            medicao.conferir_sem_achados({"categorias": {"x": {"arquivo": "a.java"}}})

    def test_reservado_insuficiente(self):
        shutil.rmtree(self.cal / "gabaritos" / "reservado")
        (self.cal / "gabaritos" / "reservado").mkdir()
        self.assertEqual(medicao.estado_reservado(self.cal)[0], "reservado insuficiente")
        codigo, saida = self.relatorio("--marco", "m", "--motivo", "teste", conjunto="reservado")
        self.assertEqual(codigo, 3)
        self.assertIn("reservado insuficiente", saida)

    def test_promover_e_irreversivel(self):
        estado = self.tmp / "estado.json"
        estado.write_text("{}\n", encoding="utf-8")
        medicao.promover("exemplo/reservado-1", "virou público", "2026-12-04", self.cal, estado)
        grupos = medicao.carregar_conjuntos(self.cal)
        self.assertIn("exemplo/reservado-1", grupos["treino"])
        self.assertNotIn("exemplo/reservado-1", grupos["reservado"])
        self.assertTrue(medicao.ja_promovido("exemplo/reservado-1", self.cal))
        sha = hashlib.sha256((self.cal / "conjuntos.json").read_bytes()).hexdigest()
        self.assertEqual(medicao.ler_json(estado)["conjuntosSha256"], sha)
        with self.assertRaises(medicao.ErroDeDados):
            medicao.promover("exemplo/reservado-1", "de novo", "2026-12-04", self.cal, estado)

    def test_promover_sem_confirmacao_nao_altera(self):
        antes = (self.cal / "conjuntos.json").read_bytes()
        import builtins
        original = builtins.input
        builtins.input = lambda _: "não"
        try:
            codigo, _ = rodar("--cal", str(self.cal), "reservado", "promover", "exemplo/reservado-1", "--motivo", "x")
        finally:
            builtins.input = original
        self.assertEqual(codigo, 1)
        self.assertEqual(antes, (self.cal / "conjuntos.json").read_bytes())


class TestComparar(unittest.TestCase):
    def comparar(self, nome, antes="antes.json"):
        return medicao.comparar(F / "propostas" / f"{nome}.json", medicao.ler_json(F / antes),
                                medicao.ler_json(F / f"depois-{nome}.json"))

    def test_melhora_fica(self):
        v = self.comparar("melhora")
        self.assertEqual(v["resultado"], "fica")
        self.assertGreater(v["ganho"]["ic95"][0], 0)

    def test_piora_em_categoria_sai(self):
        v = self.comparar("piora")
        self.assertEqual(v["resultado"], "sai")
        tol = next(c for c in v["criterios"] if c["nome"] == "tolerancia_categoria")
        self.assertFalse(tol["ok"])

    def test_igual_inconclusivo(self):
        self.assertEqual(self.comparar("igual")["resultado"], "inconclusivo")

    def test_codigos_de_saida(self):
        tmp = pathlib.Path(tempfile.mkdtemp())
        try:
            base = ["comparar", "--antes", str(F / "antes.json")]
            for nome, esperado in (("melhora", 0), ("piora", 1), ("igual", 3)):
                codigo, _ = rodar(*base, "--proposta", str(F / "propostas" / f"{nome}.json"), "--depois", str(F / f"depois-{nome}.json"),
                                  "--saida", str(tmp / f"{nome}.json"))
                self.assertEqual(codigo, esperado, nome)
                self.assertTrue((tmp / f"{nome}.json").exists())
        finally:
            shutil.rmtree(tmp)

    def test_amostra_pequena_nunca_fica(self):
        antes, depois = medicao.ler_json(F / "antes.json"), medicao.ler_json(F / "depois-melhora.json")
        for m in (antes, depois):
            m["casos"]["CWE-89"] = dict(list(sorted(m["casos"]["CWE-89"].items()))[:10])
        depois["casos"]["CWE-89"] = {k: 1 for k in depois["casos"]["CWE-89"]}
        v = medicao.comparar(F / "propostas" / "melhora.json", antes, depois)
        self.assertNotEqual(v["resultado"], "fica")
        self.assertTrue(next(c for c in v["criterios"] if c["nome"] == "ganho_minimo")["amostra_pequena"])

    def test_sem_limite_de_tempo_so_destaca(self):
        p = medicao.ler_json(F / "propostas" / "melhora.json")
        p["criterios"]["tempo_max_aumento_pct"] = None
        tmp = pathlib.Path(tempfile.mkdtemp())
        try:
            medicao.gravar_json(tmp / "p.json", p)
            depois = medicao.ler_json(F / "depois-melhora.json")
            depois["tempo"]["agregado_s"] = 300
            v = medicao.comparar(tmp / "p.json", medicao.ler_json(F / "antes.json"), depois)
            tempo = next(c for c in v["criterios"] if c["nome"] == "tempo")
            self.assertTrue(tempo["ok"])
            self.assertTrue(tempo["destaque"])
        finally:
            shutil.rmtree(tmp)

    def test_proposta_alterada_depois_da_medicao_nunca_fica(self):
        tmp = pathlib.Path(tempfile.mkdtemp())
        try:
            p = medicao.ler_json(F / "propostas" / "melhora.json")
            p["criterios"]["ganho_minimo"] = 0.01
            caminho = tmp / "melhora.json"
            medicao.gravar_json(caminho, p)
            v = medicao.comparar(caminho, medicao.ler_json(F / "antes.json"), medicao.ler_json(F / "depois-melhora.json"))
            self.assertTrue(v["pos_medida"])
            self.assertNotEqual(v["resultado"], "fica")
        finally:
            shutil.rmtree(tmp)

    def test_linha_de_base_diferente_recusa(self):
        antes = medicao.ler_json(F / "antes.json")
        antes["id"] = "outra"
        v = medicao.comparar(F / "propostas" / "melhora.json", antes, medicao.ler_json(F / "depois-melhora.json"))
        self.assertTrue(v["recusado"])

    def test_commit_diferente_recusa(self):
        depois = medicao.ler_json(F / "depois-melhora.json")
        depois["repositorios"]["cr0hn/vulnerable-node"] = "f" * 40
        v = medicao.comparar(F / "propostas" / "melhora.json", medicao.ler_json(F / "antes.json"), depois)
        self.assertTrue(v["recusado"])
        self.assertIn("commit", v["motivo"])

    def test_tempo_acima_do_limite_sai(self):
        depois = medicao.ler_json(F / "depois-melhora.json")
        depois["tempo"]["agregado_s"] = 200
        v = medicao.comparar(F / "propostas" / "melhora.json", medicao.ler_json(F / "antes.json"), depois)
        self.assertEqual(v["resultado"], "sai")

    def test_proposta_invalida(self):
        self.assertTrue(medicao.validar_proposta({"id": "x"}))
        self.assertEqual(medicao.validar_proposta(medicao.ler_json(F / "propostas" / "melhora.json")), [])


class TestAmostraERevisao(unittest.TestCase):
    def setUp(self):
        self.tmp = pathlib.Path(tempfile.mkdtemp())

    def tearDown(self):
        shutil.rmtree(self.tmp)

    def achados(self):
        return {"a/real": [{"regra": f"r{i % 3}", "arquivo": f"src/A{i}.java", "linha": i, "sev": "HIGH"} for i in range(12)],
                "b/outro": [{"regra": "r9", "arquivo": "x.ts", "linha": 1}]}

    def test_amostra_reproduzivel_cobre_regras(self):
        cr = {"a/real": {"commit": "c" * 40}}
        a = medicao.amostra(cr, self.achados(), 5, 42)
        b = medicao.amostra(cr, self.achados(), 5, 42)
        self.assertEqual(a, b)
        self.assertEqual(len(a), 5)
        self.assertEqual({x["regra"] for x in a[:3]}, {"r0", "r1", "r2"})
        self.assertTrue(all(x["repo"] == "a/real" for x in a))

    def test_amostra_cega_sem_veredito_do_agente(self):
        a = [dict(regra="r", arquivo="A.java", linha=3, repo="a/real", commit="c" * 40, veredito_agente="VP")]
        self.assertIn("| VP |", medicao.linhas_amostra(a, "2026-12-04", False)[0])
        self.assertNotIn("VP", medicao.linhas_amostra(a, "2026-12-04", True)[0])

    def test_amostra_exige_lista_aprovada_e_fora_dos_conjuntos(self):
        cal = F / "cal"
        pasta = self.tmp / "achados"
        medicao.gravar_json(pasta / "a.json", {"repo": "a/real", "achados": self.achados()["a/real"]})
        lista = {"aprovado": False, "repositorios": [{"repo": "a/real", "commit": "c" * 40}]}
        medicao.gravar_json(self.tmp / "cr.json", lista)
        args = ["--cal", str(cal), "amostra", "--codigo-real", str(self.tmp / "cr.json"), "--achados", str(pasta),
                "--n", "3", "--semente", "1", "--saida", str(self.tmp / "amostra.md"), "--data", "2026-12-04"]
        self.assertEqual(rodar(*args)[0], 1)
        self.assertFalse((self.tmp / "amostra.md").exists())
        medicao.gravar_json(self.tmp / "cr.json", dict(lista, aprovado=True))
        self.assertEqual(rodar(*args)[0], 0)
        self.assertEqual(len((self.tmp / "amostra.md").read_text(encoding="utf-8").splitlines()), 5)
        medicao.gravar_json(self.tmp / "cr.json", dict(lista, aprovado=True, repositorios=[{"repo": "cr0hn/vulnerable-node"}]))
        self.assertEqual(rodar(*args)[0], 1)

    def test_proposta_de_codigo_real_do_sentinel(self):
        d = medicao.ler_json(medicao.CAL / "codigo-real.json")
        grupos = medicao.carregar_conjuntos()
        self.assertEqual(len(d["repositorios"]), 10)
        for r in d["repositorios"]:
            self.assertFalse(any(r["repo"] in g for g in grupos.values()), r["repo"])
            self.assertRegex(r["commit"], r"^[0-9a-f]{40}$")
            self.assertTrue(set(r["pilhas"]) <= set(medicao.ESCOPO))

    def test_formato_aceito_pela_concordancia(self):
        """T068: a linha gerada pela amostra é lida por concordancia-revisao.py."""
        spec = importlib.util.spec_from_file_location("conc", AQUI / "concordancia-revisao.py")
        conc = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(conc)
        linha = medicao.linhas_amostra([dict(regra="r", arquivo="A.java", linha=3, repo="a/real", commit="c" * 40, veredito_agente="VP")],
                                       "2026-12-04 (amostra)", False)[0]
        md = self.tmp / "rev.md"
        md.write_text(linha.replace("| VP | | |", "| VP | FP | |") + "\n", encoding="utf-8")
        self.assertEqual(len(medicao.ler_revisao(md)), 1)
        r = conc.calcula(conc.ler_linhas(md))
        self.assertEqual((r["total"], r["preenchidas"], len(r["divergentes"])), (1, 1, 1))

    def test_revisao_conta_pendentes_e_concordancia(self):
        md = self.tmp / "rev.md"
        md.write_text("\n".join([
            "| Rodada | Repositório | Regra | Local | Agente | Humano | Nota |", "|---|---|---|---|---|---|---|",
            "| 2026-12-01 | a/b | `r1` (HIGH) | x | VP | VP | |",
            "| 2026-12-01 | a/b | `r1` (HIGH) | y | VP | FP | |",
            "| 2026-12-01 | a/b | `r2` | z | FP | | |"]) + "\n", encoding="utf-8")
        r = medicao.revisao(medicao.ler_revisao(md))
        self.assertEqual((r["total"], r["preenchidas"], r["pendentes"]), (3, 2, 1))
        self.assertEqual(r["concordancia"]["valor"], 0.5)
        self.assertEqual(r["regras"]["r1"]["evidencia"], "sem evidência")
        self.assertEqual(len(r["divergentes"]), 1)
        codigo, _ = rodar("revisao", "--arquivo", str(md))
        self.assertEqual(codigo, 1)

    def test_revisao_sem_vereditos_nao_falha(self):
        md = self.tmp / "rev.md"
        md.write_text("| 2026-12-01 | a/b | `r1` | x | VP | | |\n", encoding="utf-8")
        codigo, saida = rodar("revisao", "--arquivo", str(md))
        self.assertEqual(codigo, 0)
        self.assertIn("não calculável", saida)


class TestMedidaDaAuditoria(unittest.TestCase):
    """T056: auditoria-completa.sh grava Duração (s) e Arquivos de código; `medida` converte para o formato da spec 003."""

    def auditoria(self, **extra):
        a = {"status": "COMPLETED", "commitSha": "c" * 40, "startedAt": "2026-12-04T10:00:00", "completedAt": "2026-12-04T10:02:05",
             "progress": {"filesRead": 321}, "linesOfCode": 9000, "riskScore": {"overall": 71.5}, "incomplete": False}
        a.update(extra)
        return a

    def test_resumo_com_campos_novos(self):
        r = medicao.ler_resumo("# x\n\n- Nota: 71.5\n- Duração (s): 125\n- Arquivos de código: 321\n")
        self.assertEqual((r["Duração (s)"], r["Arquivos de código"]), ("125", "321"))

    def test_heredoc_do_script_gera_os_campos(self):
        script = (AQUI / "auditoria-completa.sh").read_text(encoding="utf-8")
        corpo = script.split("<<'PY'\n", 1)[1].split("\nPY\n", 1)[0]
        tmp = pathlib.Path(tempfile.mkdtemp())
        try:
            medicao.gravar_json(tmp / "auditoria.json", self.auditoria())
            medicao.gravar_json(tmp / "achados.json", [{"severity": "HIGH", "toolSource": "Opengrep", "ruleId": "r", "filePath": "A.java", "lineNumber": 3}])
            import subprocess as sp  # só no teste: roda o trecho Python do próprio script sobre a saída simulada
            r = sp.run(["python3", "-I", "-", str(tmp), "https://github.com/dono/proj.git", "main"], input=corpo, text=True, capture_output=True)
            self.assertEqual(r.returncode, 0, r.stderr)
            resumo = medicao.ler_resumo((tmp / "resumo.md").read_text(encoding="utf-8"))
            self.assertEqual(resumo["Duração (s)"], "125")
            self.assertEqual(resumo["Arquivos de código"], "321")
            self.assertIn("- Nota: 71.5", (tmp / "resumo.md").read_text(encoding="utf-8"))
        finally:
            shutil.rmtree(tmp)

    def test_medida_completa(self):
        m = medicao.medida_da_auditoria(self.auditoria(), [{"severity": "HIGH", "toolSource": "Opengrep", "ruleId": "r",
                                                             "filePath": "A.java", "lineNumber": 3}],
                                        {"Duração (s)": "125", "Arquivos de código": "321"}, "https://github.com/dono/proj.git")
        self.assertEqual(m["repo"], "dono/proj")
        self.assertTrue(m["completa"])
        self.assertEqual((m["duracao_s"], m["arquivos"]), (125, 321))
        self.assertEqual(m["achados"][0]["linha"], 3)
        self.assertIsNone(medicao.motivo_incompleta(m))

    def test_medida_incompleta_tem_motivo(self):
        m = medicao.medida_da_auditoria(self.auditoria(incomplete=True, incompleteReasons=["Trivy expirou"]), [],
                                        {"Duração (s)": "desconhecido"}, "dono/proj")
        self.assertFalse(m["completa"])
        self.assertIn("Trivy", m["motivo_incompleta"])
        self.assertIsNone(m["duracao_s"])


class TestBenchmarkJson(unittest.TestCase):
    def test_por_caso(self):
        spec = importlib.util.spec_from_file_location("bench", AQUI / "benchmark-owasp.py")
        bench = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(bench)
        casos = {"BenchmarkTest01371": ("sqli", True), "BenchmarkTest01372": ("sqli", False)}
        achados = [("sentinel-sql-injection", "src/BenchmarkTest01371.java"), ("sentinel-sql-injection", "src/BenchmarkTest01372.java")]
        tabela, _ = bench.medir(achados, casos)
        d = bench.por_caso(achados, casos, tabela, "validacao")
        self.assertEqual(d["categorias"]["sqli"], {"vuln": 1, "seguro": 1, "tp": 1, "fp": 1})
        self.assertTrue(d["casos"]["BenchmarkTest01371"]["detectado"])
        self.assertFalse(d["casos"]["BenchmarkTest01372"]["vulneravel"])


class TestBenchmarkGeneralizacao(unittest.TestCase):
    """Diferença treino × validação do OWASP Benchmark (critério do eixo 1 do placar)."""

    def setUp(self):
        spec = importlib.util.spec_from_file_location("bench", AQUI / "benchmark-owasp.py")
        self.bench = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(self.bench)

    def test_diferenca_mede_cada_conjunto_no_proprio_gabarito(self):
        gabarito = self.bench.carregar_gabarito("todos")
        # acha todo caso vulnerável do treino e nenhum da validação: treino perfeito, validação em zero
        achados = []
        for caso, (categoria, vulneravel) in gabarito.items():
            regra = next(r for r, cats in self.bench.MAPA_REGRAS.items() if categoria in cats)
            if vulneravel and int(caso[-5:]) <= self.bench.LIMITE_TREINO:
                achados.append((regra, "src/%s.java" % caso))
        treino, validacao, diferenca = self.bench.diferenca_treino_validacao(achados)
        self.assertEqual(treino, 1.0)
        self.assertEqual(validacao, 0.0)
        self.assertEqual(diferenca, 1.0)

    def test_aviso_so_quando_passa_do_limite(self):
        dentro = self.bench.avisos_generalizacao(0.76, 0.67, 0.09)
        self.assertEqual(len(dentro), 1)
        self.assertTrue(dentro[0].startswith("::notice"))
        fora = self.bench.avisos_generalizacao(0.767, 0.661, 0.106)
        self.assertEqual(len(fora), 2)
        self.assertTrue(fora[1].startswith("::warning"))
        self.assertIn("0.106", fora[1])

    def test_limite_e_o_do_placar(self):
        self.assertEqual(self.bench.LIMITE_DIFERENCA, 0.10)


class TestSeguranca(unittest.TestCase):
    def test_sem_execucao_de_codigo(self):
        fonte = (AQUI / "medicao.py").read_text(encoding="utf-8")
        for proibido in ("subprocess", "os.system", "eval(", "exec(", "import os"):
            self.assertNotIn(proibido, fonte)


if __name__ == "__main__":
    unittest.main()
