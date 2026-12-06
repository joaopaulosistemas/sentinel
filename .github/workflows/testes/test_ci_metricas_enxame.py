#!/usr/bin/env python3
"""Confere o contrato do job `metricas-enxame` do ci.yml com o que o enxame (sentinel-enxame, enxame/gh.py) lê.

O enxame acha o "antes" na última execução verde da main: procura o job de nome "Métricas para o enxame" e, nele, a
anotação de título `metricas-enxame`. Se o job não rodar em push na main, o "antes" some. Estes testes travam isso.
Uso: python3 .github/workflows/testes/test_ci_metricas_enxame.py   (precisa do PyYAML, como o resto do CI)
"""
import pathlib
import unittest

import yaml

CI = pathlib.Path(__file__).resolve().parents[1] / "ci.yml"
DADOS = yaml.safe_load(CI.read_text(encoding="utf-8"))
TEXTO = CI.read_text(encoding="utf-8")
JOB = DADOS["jobs"]["metricas-enxame"]
GATILHOS = DADOS.get("on", DADOS.get(True))  # PyYAML lê a chave `on` como True


def passo(nome_parcial):
    for p in JOB["steps"]:
        if nome_parcial in p.get("name", ""):
            return p
    raise AssertionError(f"passo '{nome_parcial}' não existe")


class MetricasDoEnxameNoCi(unittest.TestCase):
    def test_nome_do_job_e_o_que_o_enxame_procura(self):
        self.assertEqual(JOB["name"], "Métricas para o enxame")

    def test_push_na_main_dispara_a_ci(self):
        self.assertIn("main", GATILHOS["push"]["branches"])

    def test_roda_em_push_na_main(self):
        self.assertIn("github.event_name == 'push'", JOB["if"])
        self.assertIn("refs/heads/main", JOB["if"])

    def test_continua_rodando_para_enxame_e_evolucao(self):
        for trecho in ("github.event_name == 'pull_request'", "startsWith(github.head_ref, 'enxame/')",
                       "startsWith(github.base_ref, 'evolucao/')", "refs/heads/evolucao/"):
            self.assertIn(trecho, JOB["if"])

    def test_sem_dado_nao_derruba_a_main(self):
        # só o push (main e evolucao/**) tolera falha do job; no PR o job continua barrando
        regra = str(JOB.get("continue-on-error"))
        self.assertIn("github.event_name == 'push'", regra)
        self.assertNotIn("pull_request", regra)

    def test_nao_depende_de_outro_job(self):
        # depender de job que pode ser pulado deixaria o job (e o "antes") de fora; também não atrasa o PR
        self.assertNotIn("needs", JOB)

    def test_anotacao_com_o_titulo_que_o_enxame_le(self):
        self.assertIn("::notice title=metricas-enxame::", passo("Gerar metricas-enxame.json")["run"])

    def test_commit_medido_serve_para_push_e_pr(self):
        run = passo("Gerar metricas-enxame.json")["run"]
        self.assertIn("github.event.pull_request.head.sha || github.sha", run)

    def test_arquivos_alterados_no_push_vem_do_ultimo_commit(self):
        run = passo("Arquivos alterados")["run"]
        self.assertIn("git diff --name-only HEAD~1 HEAD", run)

    def test_instalacao_do_jscpd_usa_cache_do_npm(self):
        node = next(p for p in JOB["steps"] if str(p.get("uses", "")).startswith("actions/setup-node@"))
        self.assertEqual(node["with"].get("cache"), "npm")
        self.assertTrue(pathlib.Path(CI.parents[2], node["with"]["cache-dependency-path"]).exists())

    def test_este_teste_roda_na_ci(self):
        self.assertIn("test_ci_metricas_enxame.py", TEXTO.split("metricas-enxame:")[0])


if __name__ == "__main__":
    unittest.main()
