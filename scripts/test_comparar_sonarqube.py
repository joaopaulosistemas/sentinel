"""Testes de scripts/comparar-sonarqube.py com TSV de teste em scripts/fixtures/sonarqube/."""
import contextlib
import importlib.util
import io
import pathlib
import unittest

AQUI = pathlib.Path(__file__).resolve().parent
F = AQUI / "fixtures" / "sonarqube"
_spec = importlib.util.spec_from_file_location("comparar_sonarqube", AQUI / "comparar-sonarqube.py")
cmp = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(cmp)

GABARITO = {"falhas": [
    {"arquivo": "src/pages/Xss.jsx", "linha": 40, "regras": ["sentinel-react-dangerously"]},
    {"arquivo": "backend/server.js", "linha": 58, "regras": ["sentinel-node-nosql-operador"]},
]}


class CompararSonarQube(unittest.TestCase):
    def setUp(self):
        self.sentinel = cmp.medir_volta.extrair(str(F / "sentinel.tsv"), "dono/repo")
        self.sonar = cmp.medir_volta.extrair(str(F / "sonar.tsv"), "dono/repo")

    def test_cruza_pelo_arquivo_e_a_linha(self):
        ambos, so_sentinel, so_sonar = cmp.cruzar(self.sentinel, self.sonar, 3)
        self.assertEqual([(a["regra"], b["regra"]) for a, b in ambos], [("sentinel-react-dangerously", "javascript:S5247")])
        self.assertEqual([a["regra"] for a in so_sentinel], ["sentinel-node-nosql-operador"])
        self.assertEqual([b["regra"] for b in so_sonar], ["javascript:S2245"])

    def test_ruido_fica_fora_da_conta(self):
        ambos, so_sentinel, so_sonar = cmp.cruzar(self.sentinel, self.sonar, 3)
        todas = [a["regra"] for a, _ in ambos] + [a["regra"] for a in so_sentinel] + [b["regra"] for b in so_sonar]
        self.assertNotIn("eslint-no-unused-vars", todas)
        self.assertNotIn("sentinel-ts-console-log", todas)
        self.assertNotIn("javascript:S1481", todas)

    def test_tolerancia_zero_separa_linhas_diferentes(self):
        ambos, _, _ = cmp.cruzar(self.sentinel, self.sonar, 0)
        self.assertEqual(ambos, [])

    def test_recall_de_cada_ferramenta(self):
        texto = cmp.relatorio("dono/repo", self.sentinel, self.sonar, 3, GABARITO)
        self.assertIn("Recall do Sentinel no gabarito: 2/2", texto)
        self.assertIn("Recall do SonarQube no gabarito: 1/2", texto)

    def test_main_sem_argumentos_mostra_uso(self):
        saida = io.StringIO()
        with contextlib.redirect_stdout(saida):
            codigo = cmp.main(["comparar-sonarqube.py"])
        self.assertEqual(codigo, 2)


if __name__ == "__main__":
    unittest.main()
