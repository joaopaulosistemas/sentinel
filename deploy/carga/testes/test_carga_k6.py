"""Testes estáticos do teste de carga k6 (deploy/carga).

Rodar da raiz do repositório:  python -m unittest discover -s deploy/carga/testes -t .
Só biblioteca padrão: não roda o k6, confere que o script declara os limites (thresholds)
e que o README documenta exatamente os mesmos números.
"""
import re
import unittest
from pathlib import Path

RAIZ = Path(__file__).resolve().parents[3]
CARGA = RAIZ / "deploy" / "carga"
SCRIPT = CARGA / "k6-api.js"
README = CARGA / "README.md"

# Limites exigidos pela lacuna (eixo 8 do PLACAR): latência p(95) e falha abaixo de 1%.
METRICAS_OBRIGATORIAS = ("http_req_duration", "http_req_failed")
TAXA_FALHA_MAXIMA = 0.01
ENDPOINTS = ("/q/health", "/api/v1/audits")

# Uma linha do bloco thresholds:  'metrica{tag:valor}': ['expr', 'expr'],
LINHA_LIMITE = re.compile(r"""['"]?(?P<metrica>[\w.]+(?:\{[^}]*\})?)['"]?\s*:\s*\[(?P<exprs>[^\]]*)\]""")
EXPRESSAO = re.compile(r"""['"](?P<expr>[^'"]+)['"]""")


def _texto(caminho):
    return caminho.read_text(encoding="utf-8")


def _bloco_thresholds(js):
    inicio = re.search(r"thresholds\s*:\s*\{", js)
    if not inicio:
        raise AssertionError("k6-api.js não declara options.thresholds")
    profundidade, i = 1, inicio.end()
    while profundidade and i < len(js):
        profundidade += {"{": 1, "}": -1}.get(js[i], 0)
        i += 1
    return js[inicio.end():i - 1]


def limites(js):
    """Mapa métrica -> lista de expressões, lido do bloco options.thresholds."""
    resultado = {}
    for linha in LINHA_LIMITE.finditer(_bloco_thresholds(js)):
        exprs = [m.group("expr") for m in EXPRESSAO.finditer(linha.group("exprs"))]
        resultado[linha.group("metrica")] = exprs
    return resultado


class ArquivosExistemTest(unittest.TestCase):
    def test_script_e_readme_existem(self):
        self.assertTrue(SCRIPT.is_file(), f"falta {SCRIPT.relative_to(RAIZ)}")
        self.assertTrue(README.is_file(), f"falta {README.relative_to(RAIZ)}")


class LimitesDoScriptTest(unittest.TestCase):
    def setUp(self):
        self.js = _texto(SCRIPT)
        self.limites = limites(self.js)

    def test_declara_latencia_p95_e_taxa_de_falha(self):
        for metrica in METRICAS_OBRIGATORIAS:
            self.assertIn(metrica, self.limites, f"threshold global de {metrica} ausente")
        self.assertTrue(any(e.startswith("p(95)<") for e in self.limites["http_req_duration"]),
                        "http_req_duration sem limite p(95)")

    def test_taxa_de_falha_abaixo_de_um_por_cento(self):
        taxas = [float(m.group(1)) for e in self.limites["http_req_failed"]
                 for m in [re.fullmatch(r"rate\s*<\s*([\d.]+)", e)] if m]
        self.assertTrue(taxas, "http_req_failed sem expressão rate<N")
        self.assertTrue(all(t <= TAXA_FALHA_MAXIMA for t in taxas), f"taxa de falha acima de 1%: {taxas}")

    def test_cada_endpoint_tem_limite_proprio_de_p95(self):
        por_endpoint = {m: e for m, e in self.limites.items() if m.startswith("http_req_duration{")}
        self.assertEqual(len(por_endpoint), len(ENDPOINTS), f"esperado um limite por endpoint: {por_endpoint}")
        for exprs in por_endpoint.values():
            self.assertTrue(any(e.startswith("p(95)<") for e in exprs))

    def test_chama_os_dois_endpoints(self):
        for endpoint in ENDPOINTS:
            self.assertIn(endpoint, self.js)

    def test_credencial_vem_do_ambiente_e_nunca_do_codigo(self):
        self.assertIn("__ENV.SENTINEL_API_KEY", self.js)
        self.assertNotRegex(self.js, r"""['"]X-API-Key['"]\s*:\s*['"][^'"]+['"]""")
        self.assertNotRegex(self.js, r"""Bearer\s+[A-Za-z0-9._-]{8,}""")


class ReadmeTest(unittest.TestCase):
    def setUp(self):
        self.readme = _texto(README)
        self.limites = limites(_texto(SCRIPT))

    def test_readme_traz_os_mesmos_numeros_do_script(self):
        for metrica, exprs in self.limites.items():
            self.assertIn(metrica, self.readme, f"README não cita {metrica}")
            for expr in exprs:
                self.assertIn(expr, self.readme, f"README não traz o limite {metrica} {expr}")

    def test_readme_explica_como_rodar_e_que_nao_roda_no_ci(self):
        self.assertIn("k6 run", self.readme)
        self.assertIn("SENTINEL_API_KEY", self.readme)
        self.assertIn("workflow", self.readme.lower())


class LeitorDeLimitesTest(unittest.TestCase):
    """O próprio leitor: se ele não enxergar nada, os testes acima passariam em vão."""

    def test_le_metricas_com_tag_e_varias_expressoes(self):
        js = "export const options = { thresholds: {\n" \
             "  http_req_failed: ['rate<0.01'],\n" \
             "  'http_req_duration{endpoint:health}': ['p(95)<200', 'p(99)<400'],\n} };"
        self.assertEqual(limites(js), {"http_req_failed": ["rate<0.01"],
                                       "http_req_duration{endpoint:health}": ["p(95)<200", "p(99)<400"]})

    def test_sem_thresholds_falha(self):
        with self.assertRaises(AssertionError):
            limites("export const options = { vus: 1 };")


if __name__ == "__main__":
    unittest.main()
