"""Testes das checagens 5 a 8 de scripts/verificar-separacao.py (conjunto reservado, spec 003)."""
import importlib.util
import json
import pathlib
import shutil
import subprocess
import tempfile
import unittest

AQUI = pathlib.Path(__file__).resolve().parent
_spec = importlib.util.spec_from_file_location("verificar_separacao", AQUI / "verificar-separacao.py")
vs = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(vs)

RES = "exemplo/reservado-1"


def gravar(caminho, dados):
    caminho.parent.mkdir(parents=True, exist_ok=True)
    caminho.write_text(json.dumps(dados, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")


class Base(unittest.TestCase):
    """Monta uma raiz falsa com conjuntos.json, gabaritos e consultas; aponta o módulo para ela."""

    def setUp(self):
        self.raiz = pathlib.Path(tempfile.mkdtemp())
        self.cal = self.raiz / "audit-rules" / "calibracao"
        gravar(self.cal / "conjuntos.json", {"treino": {"repositorios_fixos": ["a/treino"]},
                                             "validacao": {"repositorios_fixos": ["b/validacao"]},
                                             "reservado": {"repositorios_fixos": [RES]}})
        (self.cal / "gabaritos" / "validacao").mkdir(parents=True)
        gravar(self.cal / "gabaritos" / "reservado" / "exemplo__reservado-1.json",
               {"repo": RES, "falhas": [{"cwe": "CWE-79", "fonte": "https://exemplo.invalid/aviso"}]})
        gravar(self.cal / "reservado" / "consultas.json", {"consultas": []})
        self.antigos = vs.RAIZ, vs.CAL
        vs.RAIZ, vs.CAL = self.raiz, self.cal

    def tearDown(self):
        vs.RAIZ, vs.CAL = self.antigos
        shutil.rmtree(self.raiz)

    def todos(self):
        return [str(p.relative_to(self.raiz)) for p in self.raiz.rglob("*") if p.is_file()]


class TestGrupos(Base):
    def test_reservado_tambem_em_treino_e_erro(self):
        erros = vs.checar_grupos({"a/treino", RES}, {"b/validacao"}, {RES})
        self.assertEqual(len(erros), 1)
        self.assertIn("reservado e em treino", erros[0])

    def test_grupos_separados_ok(self):
        self.assertEqual(vs.checar_grupos({"a/treino"}, {"b/validacao"}, {RES}), [])


class TestGabaritosReservado(Base):
    def test_gabarito_no_lugar_certo_ok(self):
        self.assertEqual(vs.checar_gabaritos_reservado({RES}), [])

    def test_gabarito_fora_da_pasta_e_erro(self):
        gravar(self.cal / "gabaritos" / "x.json", {"repo": RES, "falhas": []})
        self.assertTrue(any("fora de gabaritos/reservado" in e for e in vs.checar_gabaritos_reservado({RES})))

    def test_falha_sem_fonte_e_erro(self):
        gravar(self.cal / "gabaritos" / "reservado" / "exemplo__reservado-1.json", {"repo": RES, "falhas": [{"cwe": "CWE-79"}]})
        self.assertTrue(any("sem `fonte`" in e for e in vs.checar_gabaritos_reservado({RES})))

    def test_leiame_sem_repo_e_ignorado(self):
        gravar(self.cal / "gabaritos" / "reservado" / "LEIAME.json", {"regras": ["ninguém lê o código"]})
        self.assertEqual(vs.checar_gabaritos_reservado({RES}), [])


class TestNomes(Base):
    def test_nome_em_arquivo_permitido_ok(self):
        self.assertEqual(vs.checar_nomes_reservados({RES}, self.todos()), [])

    def test_nome_em_regra_e_erro(self):
        regra = self.raiz / "audit-rules" / "packs" / "core" / "x.yml"
        regra.parent.mkdir(parents=True)
        regra.write_text(f"# visto em {RES}\n", encoding="utf-8")
        erros = vs.checar_nomes_reservados({RES}, self.todos())
        self.assertEqual(len(erros), 1)
        self.assertIn("x.yml", erros[0])

    def test_medicao_do_reservado_com_achados_e_erro(self):
        for chave in ("achados", "arquivo", "linha"):
            gravar(self.raiz / "docs" / "evolucao" / "medicao" / "20261204-reservado.json",
                   {"conjunto": "reservado", "categorias": {"CWE-79": {chave: 1}}})
            erros = vs.checar_nomes_reservados({RES}, self.todos())
            self.assertTrue(any("só contagens" in e for e in erros), chave)

    def test_medicao_do_reservado_so_com_contagens_ok(self):
        gravar(self.raiz / "docs" / "evolucao" / "medicao" / "20261204-reservado.json",
               {"conjunto": "reservado", "categorias": {"CWE-79": {"tp": 1, "casos": 2}}})
        self.assertEqual(vs.checar_nomes_reservados({RES}, self.todos()), [])


class TestConsultas(Base):
    """Checagem 8 com um repositório git de verdade: a base tem uma consulta."""

    def setUp(self):
        super().setUp()
        self.consulta = {"data": "2026-12-04", "versao_sentinel": "1.0.0", "marco": "m0", "motivo": "linha de base", "medicao": "x"}
        gravar(self.cal / "reservado" / "consultas.json", {"consultas": [self.consulta]})
        g = ["git", "-c", "user.email=t@t", "-c", "user.name=t"]
        subprocess.run(["git", "init", "-q", "-b", "main"], cwd=self.raiz, check=True)
        subprocess.run(g + ["add", "."], cwd=self.raiz, check=True)
        subprocess.run(g + ["commit", "-qm", "base"], cwd=self.raiz, check=True)

    def test_acrescentar_e_aceito(self):
        gravar(self.cal / "reservado" / "consultas.json", {"consultas": [self.consulta, dict(self.consulta, marco="m1")]})
        self.assertEqual(vs.checar_consultas("main"), [])

    def test_editar_e_erro(self):
        gravar(self.cal / "reservado" / "consultas.json", {"consultas": [dict(self.consulta, motivo="outro")]})
        self.assertTrue(vs.checar_consultas("main"))

    def test_remover_e_erro(self):
        gravar(self.cal / "reservado" / "consultas.json", {"consultas": []})
        self.assertTrue(vs.checar_consultas("main"))

    def test_sem_a_ref_nao_falha(self):
        self.assertEqual(vs.checar_consultas("ref-que-nao-existe"), [])


class TestEstado(Base):
    def test_reservado_insuficiente(self):
        self.assertIsNone(vs.estado_reservado({RES}))
        self.assertIn("reservado insuficiente", vs.estado_reservado(set()))
        self.assertIn("reservado insuficiente", vs.estado_reservado({"outro/repo"}))


class TestRepositorioReal(unittest.TestCase):
    def test_sentinel_passa_na_separacao(self):
        r = subprocess.run(["python3", "-I", str(AQUI / "verificar-separacao.py")], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stdout)


if __name__ == "__main__":
    unittest.main()
