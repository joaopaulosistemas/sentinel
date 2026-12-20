"""Testes de scripts/testar-pacote.py: pacotes sintéticos (precisam do Semgrep) e o motor/--taint-intrafile do Opengrep (L-025); sem o motor, são pulados."""
import importlib.util
import os
import shutil
import tempfile
import textwrap
import unittest
from unittest import mock

AQUI = os.path.dirname(os.path.abspath(__file__))
_spec = importlib.util.spec_from_file_location("testar_pacote", os.path.join(AQUI, "testar-pacote.py"))
testar_pacote = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(testar_pacote)

REGRA_JAVA = """\
rules:
  - id: sentinel-x-exit
    pattern: System.exit(...)
    message: m
    severity: WARNING
    languages: [java]
"""
REGRA_YAML = """\
rules:
  - id: sentinel-x-privileged
    pattern-regex: '(?m)^[ \\t]*privileged:[ \\t]*true\\b'
    message: m
    severity: ERROR
    languages: [regex]
    paths:
      include: ["*.yml", "*.yaml"]
"""
TESTE_JAVA = """\
class A {
    void m() {
        // ruleid: sentinel-x-exit
        System.exit(1);
        // ok: sentinel-x-exit
        run();
    }
}
"""


def _pacote(raiz, regras, testes):
    pacote = os.path.join(raiz, "pacote")
    for pasta, arquivos in (("rules", regras), ("tests", testes)):
        os.makedirs(os.path.join(pacote, pasta), exist_ok=True)
        for nome, texto in arquivos.items():
            with open(os.path.join(pacote, pasta, nome), "w", encoding="utf-8") as f:
                f.write(textwrap.dedent(texto))
    return pacote


@unittest.skipUnless(shutil.which("semgrep"), "semgrep não instalado")
class RunnerDePacote(unittest.TestCase):
    def verifica(self, regras, testes):
        with tempfile.TemporaryDirectory() as raiz:
            return testar_pacote.verifica(_pacote(raiz, regras, testes))

    def test_pacote_completo_passa(self):
        self.assertEqual([], self.verifica({"a.yml": REGRA_JAVA}, {"a.java": TESTE_JAVA}))

    def test_teste_orfao_sem_arquivo_de_regras_de_mesmo_nome_e_executado(self):
        # `orfao.java` não tem `orfao.yml`: o `semgrep --test` puro ignorava o arquivo em silêncio
        self.assertEqual([], self.verifica({"a.yml": REGRA_JAVA}, {"orfao.java": TESTE_JAVA}))

    def test_teste_orfao_que_falha_e_apontado(self):
        errado = TESTE_JAVA.replace("System.exit(1);", "run();")      # `ruleid:` numa linha que a regra não marca
        problemas = self.verifica({"a.yml": REGRA_JAVA}, {"orfao.java": errado})
        self.assertTrue(any("teste falhou" in p for p in problemas), problemas)

    def test_regra_sem_nenhum_teste_e_apontada(self):
        problemas = self.verifica({"a.yml": REGRA_JAVA}, {"outra.java": "class B {}\n"})
        self.assertTrue(any("sentinel-x-exit" in p and "não foi executada" in p for p in problemas), problemas)

    def test_teste_que_cita_regra_inexistente_e_apontado(self):
        # regra renomeada ou digitada errado: antes o teste era ignorado em silêncio e o pacote passava
        errado = TESTE_JAVA.replace("ruleid: sentinel-x-exit", "ruleid: sentinel-x-sair")
        problemas = self.verifica({"a.yml": REGRA_JAVA}, {"a.java": errado})
        self.assertTrue(any("sentinel-x-sair" in p and "não existe no pacote" in p for p in problemas), problemas)

    def test_regra_sem_caso_ok_e_apontada(self):
        so_positivo = "class A {\n    void m() {\n        // ruleid: sentinel-x-exit\n        System.exit(1);\n    }\n}\n"
        problemas = self.verifica({"a.yml": REGRA_JAVA}, {"a.java": so_positivo})
        self.assertTrue(any("sentinel-x-exit" in p and "`ok:`" in p for p in problemas), problemas)

    def test_alvo_yaml_e_executado_como_test_yaml(self):
        positivo = "services:\n  app:\n    # ruleid: sentinel-x-privileged\n    privileged: true\n"
        negativo = "services:\n  app:\n    # ok: sentinel-x-privileged\n    privileged: false\n"
        self.assertEqual([], self.verifica({"c.yml": REGRA_YAML}, {"c.yml": positivo, "c.negativos.yml": negativo}))

    def test_arquivo_so_com_ok_que_casa_a_regra_e_apontado(self):
        positivo = "services:\n  app:\n    # ruleid: sentinel-x-privileged\n    privileged: true\n"
        errado = "services:\n  app:\n    # ok: sentinel-x-privileged\n    privileged: true\n"
        problemas = self.verifica({"c.yml": REGRA_YAML}, {"c.yml": positivo, "c.negativos.yml": errado})
        self.assertTrue(any("só tem casos `ok:`" in p for p in problemas), problemas)

    def test_arquivo_so_com_ok_correto_conta_como_caso_negativo(self):
        so_ok = "class A {\n    void m() {\n        // ok: sentinel-x-exit\n        run();\n    }\n}\n"
        positivo = "class A {\n    void m() {\n        // ruleid: sentinel-x-exit\n        System.exit(1);\n    }\n}\n"
        self.assertEqual([], self.verifica({"a.yml": REGRA_JAVA}, {"a.java": positivo, "a.negativos.java": so_ok}))


REGRA_TAINT = """\
rules:
  - id: sentinel-x-taint
    mode: taint
    pattern-sources:
      - pattern: source()
    pattern-sinks:
      - pattern: sink(...)
    message: m
    severity: ERROR
    languages: [java]
"""
# a origem só chega ao sink por dentro de outro método: exige a análise entre funções do mesmo arquivo
TESTE_TAINT = """\
class A {
    String get() { return source(); }
    void m() {
        // ruleid: sentinel-x-taint
        sink(get());
    }
    void n() {
        // ok: sentinel-x-taint
        sink("fixo");
    }
}
"""


def _pacote_taint(raiz):
    pacote = os.path.join(raiz, "pacote")
    for pasta, nome, texto in (("rules", "a.yml", REGRA_TAINT), ("tests", "a.java", TESTE_TAINT)):
        os.makedirs(os.path.join(pacote, pasta), exist_ok=True)
        with open(os.path.join(pacote, pasta, nome), "w", encoding="utf-8") as f:
            f.write(textwrap.dedent(texto))
    return pacote


class EscolhaDoMotor(unittest.TestCase):
    def test_opengrep_no_path_e_preferido(self):
        with mock.patch.dict(os.environ, {"TESTAR_PACOTE_MOTOR": ""}), mock.patch("shutil.which", return_value="/x/opengrep"):
            self.assertEqual("opengrep", testar_pacote.motor())

    def test_sem_opengrep_cai_para_semgrep(self):
        with mock.patch.dict(os.environ, {"TESTAR_PACOTE_MOTOR": ""}), mock.patch("shutil.which", return_value=None):
            self.assertEqual("semgrep", testar_pacote.motor())

    def test_variavel_de_ambiente_forca_o_motor(self):
        with mock.patch.dict(os.environ, {"TESTAR_PACOTE_MOTOR": "semgrep"}), mock.patch("shutil.which", return_value="/x/opengrep"):
            self.assertEqual("semgrep", testar_pacote.motor())

    def test_varredura_do_opengrep_leva_a_flag_de_taint_e_a_do_semgrep_nao(self):
        with mock.patch.dict(os.environ, {"TESTAR_PACOTE_MOTOR": "opengrep"}):
            self.assertIn("--taint-intrafile", testar_pacote.comando_varredura("c", "t"))
        with mock.patch.dict(os.environ, {"TESTAR_PACOTE_MOTOR": "semgrep"}):
            self.assertNotIn("--taint-intrafile", testar_pacote.comando_varredura("c", "t"))


class LinhasEsperadas(unittest.TestCase):
    def test_ruleid_marca_a_linha_seguinte_e_ok_so_registra_a_regra(self):
        texto = "// ruleid: a, b\ncodigo\n# ok: c\nlimpo\n<!-- ruleid: x.y.d -->\nmarcado\n// todoruleid: e\nx\n"
        self.assertEqual({"a": {2}, "b": {2}, "c": set(), "d": {6}}, testar_pacote.linhas_esperadas(texto))


@unittest.skipUnless(shutil.which("opengrep"), "opengrep não instalado")
class TaintEntreFuncoes(unittest.TestCase):
    def roda(self, motor):
        with tempfile.TemporaryDirectory() as raiz, mock.patch.dict(os.environ, {"TESTAR_PACOTE_MOTOR": motor}):
            return testar_pacote.verifica(_pacote_taint(raiz))

    def test_caso_que_depende_de_taint_entre_funcoes_passa_com_a_flag(self):
        self.assertEqual([], self.roda("opengrep"))

    def test_o_mesmo_caso_falha_sem_a_flag(self):
        # prova de que o harness agora enxerga o que a flag muda: o `scan` sem ela não acha o `ruleid:`
        with tempfile.TemporaryDirectory() as raiz:
            pacote = _pacote_taint(raiz)
            with mock.patch.dict(os.environ, {"TESTAR_PACOTE_MOTOR": "opengrep"}), \
                 mock.patch.object(testar_pacote, "comando_varredura",
                                   lambda c, a: ["opengrep", "--json", "--quiet", "--config", c, a]):
                problemas = testar_pacote.verifica(pacote)
        self.assertTrue(any("teste falhou" in p and "sentinel-x-taint" in p for p in problemas), problemas)

    def test_nosemgrep_na_linha_e_respeitado(self):
        regra = REGRA_TAINT.replace("pattern: sink(...)", "pattern: sink(...)")
        teste = TESTE_TAINT.replace("sink(get());", "sink(get());\n        sink(get()); // nosemgrep: sentinel-x-taint")
        with tempfile.TemporaryDirectory() as raiz, mock.patch.dict(os.environ, {"TESTAR_PACOTE_MOTOR": "opengrep"}):
            pacote = _pacote_taint(raiz)
            with open(os.path.join(pacote, "tests", "a.java"), "w", encoding="utf-8") as f:
                f.write(teste)
            self.assertEqual([], testar_pacote.verifica(pacote))


PACOTES = os.path.join(os.path.dirname(AQUI), "audit-rules", "packs")


def _chaves_de_remediacao(pacotes=PACOTES):
    """Chaves de todos os remediation/*.yml, em minúsculas, como o PackLoader instala no RemediationCatalog."""
    import glob
    import yaml
    chaves = set()
    for arquivo in glob.glob(os.path.join(pacotes, "*", "remediation", "*.y*ml")):
        with open(arquivo, encoding="utf-8") as f:
            for item in yaml.safe_load(f) or []:
                chaves.add(str(item["key"]).lower())
    return chaves


def _regras_error(pacotes=PACOTES):
    """(arquivo, id) de toda regra severity ERROR em <pacote>/rules/ (os testes ficam de fora)."""
    import glob
    import yaml
    regras = []
    for arquivo in sorted(glob.glob(os.path.join(pacotes, "*", "rules", "**", "*.y*ml"), recursive=True)):
        if f"{os.sep}tests{os.sep}" in arquivo:
            continue
        with open(arquivo, encoding="utf-8") as f:
            doc = yaml.safe_load(f)
        if not isinstance(doc, dict):
            continue
        for regra in doc.get("rules") or []:
            if str(regra.get("severity", "")).upper() == "ERROR":
                regras.append((os.path.relpath(arquivo, pacotes), regra["id"]))
    return regras


def _sem_remediacao(regras, chaves):
    """Mesma regra do RemediationCatalog.forFinding: há orientação se o id (minúsculo) CONTÉM alguma chave."""
    return [(arq, rid) for arq, rid in regras if not any(c in rid.lower() for c in chaves)]


class RemediacaoDasRegrasError(unittest.TestCase):
    """L-043: toda regra ERROR dos pacotes precisa de orientação de correção no RemediationCatalog."""

    def test_toda_regra_error_tem_remediacao(self):
        regras = _regras_error()
        self.assertTrue(regras, "nenhuma regra ERROR encontrada: caminho dos pacotes errado?")
        faltando = _sem_remediacao(regras, _chaves_de_remediacao())
        self.assertEqual([], faltando, "regras ERROR sem chave em remediation/*.yml (RemediationCatalog casa por contains)")

    def test_casamento_por_contains_como_no_catalogo(self):
        regras = [("a.yml", "Sentinel-JDBC-Senha-Fixa"), ("a.yml", "sentinel-outra")]
        self.assertEqual([("a.yml", "sentinel-outra")], _sem_remediacao(regras, {"sentinel-jdbc-senha-fixa"}))

    def test_entradas_novas_tem_summary_before_after_e_refs_owasp_e_cwe(self):
        import yaml
        arquivo = os.path.join(PACOTES, "core-security", "remediation", "remediation.yml")
        with open(arquivo, encoding="utf-8") as f:
            por_chave = {str(i["key"]).lower(): i for i in yaml.safe_load(f)}
        esperado = {
            "sentinel-jdbc-senha-fixa": "CWE-798",
            "sentinel-spring-oauth-segredo-fixo": "CWE-798",
            "sentinel-spring-usuario-memoria-senha-fixa": "CWE-798",
            "sentinel-node-node-serialize-unserialize": "CWE-502",
        }
        for chave, cwe in esperado.items():
            with self.subTest(chave=chave):
                item = por_chave.get(chave)
                self.assertIsNotNone(item, f"falta a chave {chave}")
                for campo in ("summary", "before", "after"):
                    self.assertTrue(str(item.get(campo) or "").strip(), f"{chave}: '{campo}' vazio")
                refs = item.get("refs") or []
                self.assertTrue(any("cheatsheetseries.owasp.org" in r for r in refs), f"{chave}: sem Cheat Sheet OWASP")
                numero = cwe.split("-")[1]
                self.assertIn(f"https://cwe.mitre.org/data/definitions/{numero}.html", refs, f"{chave}: sem {cwe}")


if __name__ == "__main__":
    unittest.main()
