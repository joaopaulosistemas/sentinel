"""Testes da trava de separação em scripts/gerar-dados-revisao-humana.py (Mesa de decisão, fase 3)."""
import importlib.util
import pathlib
import unittest

AQUI = pathlib.Path(__file__).resolve().parent
_spec = importlib.util.spec_from_file_location("gerar_dados_revisao_humana", AQUI / "gerar-dados-revisao-humana.py")
g = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(g)

CONJUNTOS = {
    "treino": {"repositorios": "descobertos.txt"},
    "validacao": {"repositorios_fixos": ["OWASP/NodeGoat", "appsecco/dvja"]},
    "reservado": {"repositorios_fixos": ["exemplo/reservado-1"]},
}


class Separacao(unittest.TestCase):
    def test_amostra_so_de_treino_passa(self):
        self.assertEqual(g.conferir_separacao([{"repo": "veracode/verademo"}], CONJUNTOS), [])

    def test_repositorio_de_validacao_ou_reservado_e_apontado_sem_diferenciar_maiusculas(self):
        linhas = [{"repo": "owasp/nodegoat"}, {"repo": "exemplo/reservado-1"}, {"repo": "veracode/verademo"}, {"repo": "OWASP/NodeGoat"}]
        self.assertEqual(g.conferir_separacao(linhas, CONJUNTOS), ["OWASP/NodeGoat", "exemplo/reservado-1", "owasp/nodegoat"])

    def test_conjuntos_sem_grupos_nao_quebra(self):
        self.assertEqual(g.conferir_separacao([{"repo": "a/b"}], {}), [])

    def test_amostra_real_do_repositorio_respeita_a_separacao(self):
        import json
        raiz = AQUI.parent
        conjuntos = json.load(open(raiz / "audit-rules/calibracao/conjuntos.json", encoding="utf-8"))
        linhas = [{"repo": c[1]} for c in g.conc.ler_linhas(str(raiz / "docs/evolucao/revisao-humana.md"))]
        self.assertEqual(g.conferir_separacao(linhas, conjuntos), [])


if __name__ == "__main__":
    unittest.main()
