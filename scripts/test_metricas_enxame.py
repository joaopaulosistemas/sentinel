"""Testes de scripts/metricas-enxame.py (artefato `metricas-enxame` publicado pela CI para o enxame)."""
import contextlib
import importlib.util
import io
import json
import pathlib
import shutil
import tempfile
import unittest

AQUI = pathlib.Path(__file__).resolve().parent
_spec = importlib.util.spec_from_file_location("metricas_enxame", AQUI / "metricas-enxame.py")
me = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(me)
SHA = "b" * 40


class Base(unittest.TestCase):
    def setUp(self):
        self.tmp = pathlib.Path(tempfile.mkdtemp())

    def tearDown(self):
        shutil.rmtree(self.tmp)

    def escrever(self, rel, texto):
        p = self.tmp / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(texto, encoding="utf-8")
        return p


class TestRecall(unittest.TestCase):
    def test_soma_categorias(self):
        b = {"conjunto": "validacao", "categorias": {"sqli": {"vuln": 10, "seguro": 10, "tp": 6, "fp": 1},
                                                    "xss": {"vuln": 10, "seguro": 30, "tp": 4, "fp": 3}}}
        self.assertEqual(me.recall_e_fp(b), (50.0, 10.0))

    def test_recusa_conjunto_de_treino(self):
        with self.assertRaises(ValueError):
            me.recall_e_fp({"conjunto": "treino", "categorias": {}})


class TestRegrasSemTeste(Base):
    def test_regra_sem_ok_ou_sem_ruleid(self):
        self.escrever("packs/p/rules/a.yml", "rules:\n  - id: regra-boa\n  - id: regra-sem-ok\n  - id: 'regra-sem-ruleid'\n")
        self.escrever("packs/p/rules/b-sql.yml", "rules:\n  - id: regra-sql\n")
        self.escrever("packs/p/tests/a.java", "// ruleid: regra-boa\n// ok: regra-boa\n// ruleid: regra-sem-ok\n// ok: regra-sem-ruleid\n")
        self.escrever("packs/sem-testes/rules/c.yml", "rules:\n  - id: fora\n")
        self.assertEqual(me.regras_sem_teste(self.tmp / "packs"), ["regra-sem-ok", "regra-sem-ruleid"])

    def test_pacotes_reais_tem_testes(self):
        self.assertEqual(me.regras_sem_teste(AQUI.parent / "audit-rules" / "packs"), [])


class TestDuplicacao(Base):
    def test_so_conta_arquivos_alterados(self):
        self.escrever("src/A.java", "\n".join(f"linha {i}" for i in range(100)) + "\n")
        self.escrever("src/B.java", "x\n" * 100)
        rel = {"duplicates": [{"firstFile": {"name": "src/A.java", "start": 1, "end": 10},
                               "secondFile": {"name": "src/B.java", "start": 1, "end": 10}},
                              {"firstFile": {"name": "./src/A.java", "start": 5, "end": 14},
                               "secondFile": {"name": "src/C.java", "start": 1, "end": 10}}]}
        self.assertEqual(me.duplicacao(rel, ["src/A.java", "docs/x.md"], self.tmp), 14.0)

    def test_sem_codigo_alterado_e_zero(self):
        self.assertEqual(me.duplicacao({"duplicates": []}, ["README.md"], self.tmp), 0.0)


class TestSaida(Base):
    def test_contrato_completo(self):
        bench = self.escrever("bench.json", json.dumps({"conjunto": "validacao", "categorias": {"sqli": {"vuln": 4, "seguro": 4, "tp": 3, "fp": 1}}, "casos": {}}))
        jscpd = self.escrever("jscpd.json", json.dumps({"duplicates": []}))
        alt = self.escrever("alterados.txt", "README.md\n")
        saida = self.tmp / "m.json"
        with contextlib.redirect_stdout(io.StringIO()):
            codigo = me.main(["--commit", SHA, "--benchmark", str(bench), "--pacotes", str(AQUI.parent / "audit-rules" / "packs"),
                              "--jscpd", str(jscpd), "--alterados", str(alt), "--saida", str(saida)])
        self.assertEqual(codigo, 0)
        m = json.loads(saida.read_text(encoding="utf-8"))
        self.assertEqual(set(m), {"versao", "commit", "recall_validacao", "falso_positivo", "regras_sem_teste", "duplicacao_pct"})
        self.assertEqual((m["versao"], m["commit"], m["recall_validacao"], m["falso_positivo"]), (1, SHA, 75.0, 25.0))
        self.assertEqual(m["regras_sem_teste"], [])
        self.assertEqual(m["duplicacao_pct"], 0.0)

    def test_sem_entradas_fica_nulo(self):
        saida = self.tmp / "m.json"
        with contextlib.redirect_stdout(io.StringIO()):
            me.main(["--commit", SHA, "--saida", str(saida)])
        m = json.loads(saida.read_text(encoding="utf-8"))
        self.assertIsNone(m["recall_validacao"])
        self.assertIsNone(m["regras_sem_teste"])

    def test_commit_invalido(self):
        with contextlib.redirect_stdout(io.StringIO()):
            self.assertEqual(me.main(["--commit", "main"]), 2)


if __name__ == "__main__":
    unittest.main()
