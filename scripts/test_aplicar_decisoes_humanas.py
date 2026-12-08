"""Testes de scripts/aplicar-decisoes-humanas.py (Mesa de decisão, fase 2)."""
import importlib.util
import json
import pathlib
import tempfile
import unittest

AQUI = pathlib.Path(__file__).resolve().parent
_spec = importlib.util.spec_from_file_location("aplicar_decisoes_humanas", AQUI / "aplicar-decisoes-humanas.py")
adh = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(adh)


def decisao(**extra):
    base = {"id": "L-040", "origem": "enxame", "tipo": "aprovado", "nota": "", "em": "2026-12-07T10:00:00Z"}
    base.update(extra)
    return base


def arquivo(*decisoes):
    return {"versao": 1, "geradoEm": None, "decisoes": list(decisoes)}


class Validar(unittest.TestCase):
    def test_arquivo_vazio_e_valido(self):
        self.assertEqual(adh.validar(arquivo()), [])

    def test_decisao_do_enxame_com_comando_e_valida(self):
        self.assertEqual(adh.validar(arquivo(decisao(comando="python -m enxame aprovar L-040"))), [])

    def test_rejeitar_sem_motivo_falha(self):
        problemas = adh.validar(arquivo(decisao(tipo="rejeitado", nota="  ")))
        self.assertTrue(any("motivo" in p for p in problemas))

    def test_id_repetido_falha(self):
        problemas = adh.validar(arquivo(decisao(), decisao()))
        self.assertTrue(any("repetido" in p for p in problemas))

    def test_origem_e_tipo_desconhecidos_falham(self):
        problemas = adh.validar(arquivo(decisao(origem="outra", tipo="talvez")))
        self.assertEqual(len(problemas), 2)

    def test_comando_fora_do_enxame_ou_em_registrado_falha(self):
        self.assertTrue(adh.validar(arquivo(decisao(origem="ciclo", comando="x"))))
        self.assertTrue(adh.validar(arquivo(decisao(tipo="registrado", comando="x"))))

    def test_versao_errada_e_raiz_invalida(self):
        self.assertTrue(adh.validar({"versao": 2, "decisoes": []}))
        self.assertTrue(adh.validar([]))
        self.assertTrue(adh.validar({"versao": 1, "decisoes": "x"}))


class Principal(unittest.TestCase):
    def rodar(self, conteudo, *flags):
        with tempfile.TemporaryDirectory() as d:
            caminho = pathlib.Path(d) / "decisoes.json"
            caminho.write_text(conteudo if isinstance(conteudo, str) else json.dumps(conteudo), encoding="utf-8")
            return adh.main([*flags, str(caminho)])

    def test_check_aceita_arquivo_valido(self):
        self.assertEqual(self.rodar(arquivo(decisao()), "--check"), 0)

    def test_check_recusa_json_quebrado_e_arquivo_invalido(self):
        self.assertEqual(self.rodar("{", "--check"), 1)
        self.assertEqual(self.rodar(arquivo(decisao(tipo="rejeitado")), "--check"), 1)

    def test_arquivo_inexistente_falha(self):
        self.assertEqual(adh.main(["/nao/existe.json"]), 1)

    def test_resumo_lista_os_comandos_do_enxame(self):
        dados = arquivo(decisao(comando="python -m enxame aprovar L-040"), decisao(id="protecao-main", origem="ciclo", tipo="registrado", nota="feito"))
        linhas = adh.resumo(dados)
        self.assertIn("2 decisões: 1 aprovado, 1 registrado", linhas[0])
        self.assertIn("  python -m enxame aprovar L-040", linhas)

    def test_arquivo_do_repositorio_esta_valido(self):
        self.assertEqual(adh.main(["--check"]), 0)


if __name__ == "__main__":
    unittest.main()
