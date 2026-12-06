"""Testes do chart Helm do Sentinel (deploy/helm/sentinel).

Rodar da raiz do repositório:  python -m unittest discover -s deploy/helm/testes
- Os testes estáticos leem values.yaml e os templates (precisam só do PyYAML, já em scripts/requirements-ci.txt).
- Os testes de renderização usam o helm (HELM=/caminho ou helm no PATH) e são pulados sem ele.
- A validação de esquema usa o kubeconform (KUBECONFORM=/caminho ou no PATH); sem ele, é pulada.
  KUBECONFORM_K8S escolhe a versão do Kubernetes (padrão 1.30.0).
"""
import os
import re
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

import yaml

RAIZ = Path(__file__).resolve().parents[3]
CHART = RAIZ / "deploy" / "helm" / "sentinel"
DIGEST = "sha256:" + "0123456789abcdef" * 4
BASE = ["--set", "secrets.dbPassword=ci"]
COMPONENTES = ("api", "dashboard", "database")


def _ferramenta(variavel, nome):
    return os.environ.get(variavel) or shutil.which(nome)


HELM = _ferramenta("HELM", "helm")
KUBECONFORM = _ferramenta("KUBECONFORM", "kubeconform")


def _values():
    return yaml.safe_load((CHART / "values.yaml").read_text(encoding="utf-8"))


def _template(*extra):
    return subprocess.run([HELM, "template", "sentinel", str(CHART), *BASE, *extra],
                          capture_output=True, text=True, cwd=RAIZ)


def _renderizar(*extra):
    r = _template(*extra)
    if r.returncode != 0:
        raise AssertionError(f"helm template falhou: {r.stderr}")
    return r.stdout, [d for d in yaml.safe_load_all(r.stdout) if d]


def _conteineres(docs):
    for d in docs:
        if d.get("kind") in ("Deployment", "StatefulSet"):
            pod = d["spec"]["template"]["spec"]
            for c in pod["containers"]:
                yield d["metadata"]["name"], pod, c


class ValoresPadraoTest(unittest.TestCase):
    """O que vale sem renderizar: os padrões de values.yaml."""

    def test_todo_componente_tem_requests_e_limits_de_cpu_e_memoria(self):
        v = _values()
        for comp in COMPONENTES:
            res = v[comp].get("resources") or {}
            for tipo in ("requests", "limits"):
                for recurso in ("cpu", "memory"):
                    with self.subTest(componente=comp, tipo=tipo, recurso=recurso):
                        self.assertIn(recurso, res.get(tipo) or {})

    def test_imagens_tem_tag_fixa_e_campo_de_digest_opcional(self):
        v = _values()
        for comp in COMPONENTES:
            with self.subTest(componente=comp):
                imagem = v[comp]["image"]
                nome = imagem.rsplit("/", 1)[-1]
                self.assertIn(":", nome, "imagem sem tag")
                self.assertFalse(imagem.endswith(":latest"))
                self.assertIn("imageDigest", v[comp])
                self.assertEqual(v[comp]["imageDigest"], "", "digest padrão vazio (tag como alternativa)")

    def test_formato_das_tags_continua_o_que_sincronizar_versao_espera(self):
        texto = (CHART / "values.yaml").read_text(encoding="utf-8")
        self.assertRegex(texto, r"image: sentinel-audit-api:[\w.\-]+")
        self.assertRegex(texto, r"image: sentinel-audit-dashboard:[\w.\-]+")

    def test_probes_da_api_e_do_painel_sao_configuraveis(self):
        v = _values()
        self.assertIn("startup", v["api"]["probes"])
        for comp in ("api", "dashboard"):
            for probe in ("readiness", "liveness"):
                with self.subTest(componente=comp, probe=probe):
                    p = v[comp]["probes"][probe]
                    self.assertIn("httpGet", p)
                    self.assertIn("timeoutSeconds", p)

    def test_readiness_da_api_aponta_para_a_rota_que_confere_o_banco(self):
        probes = _values()["api"]["probes"]
        self.assertEqual(probes["readiness"]["httpGet"]["path"], "/api/v1/health/ready")
        self.assertEqual(probes["startup"]["httpGet"]["path"], "/api/v1/health")
        self.assertEqual(probes["liveness"]["httpGet"]["path"], "/api/v1/health")

    def test_conteineres_sem_escalada_de_privilegio(self):
        v = _values()
        for comp in COMPONENTES:
            with self.subTest(componente=comp):
                sc = v[comp]["securityContext"]
                self.assertIs(sc["allowPrivilegeEscalation"], False)
                self.assertEqual(sc["capabilities"]["drop"], ["ALL"])
                self.assertEqual(v[comp]["podSecurityContext"]["seccompProfile"]["type"], "RuntimeDefault")

    def test_templates_nao_tem_imagem_literal(self):
        for nome in ("api.yaml", "dashboard.yaml", "postgres.yaml"):
            with self.subTest(template=nome):
                texto = (CHART / "templates" / nome).read_text(encoding="utf-8")
                for linha in texto.splitlines():
                    if re.match(r"\s*image:", linha):
                        self.assertIn('include "sentinel.image"', linha)


@unittest.skipUnless(HELM, "helm ausente (defina HELM ou ponha no PATH)")
class RenderizacaoTest(unittest.TestCase):

    def test_todo_conteiner_tem_probes_e_limites(self):
        _, docs = _renderizar()
        vistos = 0
        for dono, _, c in _conteineres(docs):
            vistos += 1
            with self.subTest(recurso=dono):
                self.assertIn("readinessProbe", c)
                self.assertIn("livenessProbe", c)
                for recurso in ("cpu", "memory"):
                    self.assertIn(recurso, c["resources"]["limits"])
                    self.assertIn(recurso, c["resources"]["requests"])
                self.assertIs(c["securityContext"]["allowPrivilegeEscalation"], False)
        self.assertEqual(vistos, 3, "api, dashboard e postgres")

    def test_api_tem_startup_probe_no_health(self):
        _, docs = _renderizar()
        api = next(c for dono, _, c in _conteineres(docs) if dono == "sentinel-api")
        self.assertEqual(api["startupProbe"]["httpGet"]["path"], "/api/v1/health")

    def test_api_readiness_confere_o_banco_e_liveness_nao(self):
        _, docs = _renderizar()
        api = next(c for dono, _, c in _conteineres(docs) if dono == "sentinel-api")
        self.assertEqual(api["readinessProbe"]["httpGet"]["path"], "/api/v1/health/ready")
        self.assertEqual(api["livenessProbe"]["httpGet"]["path"], "/api/v1/health")

    def test_painel_roda_como_nao_root(self):
        _, docs = _renderizar()
        pod = next(p for dono, p, _ in _conteineres(docs) if dono == "sentinel-dashboard")
        self.assertIs(pod["securityContext"]["runAsNonRoot"], True)
        self.assertEqual(pod["securityContext"]["runAsUser"], 101)

    def test_sem_digest_usa_a_tag(self):
        _, docs = _renderizar()
        imagens = {dono: c["image"] for dono, _, c in _conteineres(docs)}
        self.assertTrue(imagens["sentinel-api"].startswith("sentinel-audit-api:"))
        self.assertNotIn("@", "".join(imagens.values()))

    def test_digest_fixa_a_imagem_de_cada_componente(self):
        _, docs = _renderizar("--set", f"api.imageDigest={DIGEST}", "--set", f"dashboard.imageDigest={DIGEST}",
                              "--set", f"database.imageDigest={DIGEST}")
        for dono, _, c in _conteineres(docs):
            with self.subTest(recurso=dono):
                self.assertTrue(c["image"].endswith("@" + DIGEST), c["image"])

    def test_digest_invalido_e_recusado(self):
        for ruim in ("sha256:abc", "md5:" + "0" * 32, "sha256:" + "A" * 64):
            with self.subTest(digest=ruim):
                r = _template("--set", f"api.imageDigest={ruim}")
                self.assertNotEqual(r.returncode, 0)
                self.assertIn("api.imageDigest", r.stderr)

    def test_latest_ou_sem_tag_sem_digest_e_recusado(self):
        for ruim in ("registro.local/sentinel-audit-api:latest", "registro.local:5000/sentinel-audit-api"):
            with self.subTest(imagem=ruim):
                r = _template("--set", f"api.image={ruim}")
                self.assertNotEqual(r.returncode, 0)
                self.assertIn("api.image", r.stderr)

    def test_latest_com_digest_e_aceito(self):
        _, docs = _renderizar("--set", "api.image=registro.local/sentinel-audit-api:latest",
                              "--set", f"api.imageDigest={DIGEST}")
        api = next(c for dono, _, c in _conteineres(docs) if dono == "sentinel-api")
        self.assertEqual(api["image"], f"registro.local/sentinel-audit-api:latest@{DIGEST}")

    def test_banco_externo_nao_gera_postgres(self):
        _, docs = _renderizar("--set", "database.internal=false", "--set", "database.url=jdbc:postgresql://db:5432/x")
        self.assertNotIn("StatefulSet", [d["kind"] for d in docs])


@unittest.skipUnless(HELM and KUBECONFORM, "helm ou kubeconform ausente")
class EsquemaKubernetesTest(unittest.TestCase):
    """kubeconform -strict no lugar de um cluster real: rejeita campo desconhecido ou tipo errado."""

    VARIANTES = {
        "padrao": [],
        "digest-e-ingress": ["--set", f"api.imageDigest={DIGEST}", "--set", f"dashboard.imageDigest={DIGEST}",
                             "--set", f"database.imageDigest={DIGEST}", "--set", "ingress.enabled=true",
                             "--set", "ingress.allowWithoutLogin=true"],
        "banco-externo": ["--set", "database.internal=false", "--set", "database.url=jdbc:postgresql://db:5432/x",
                          "--set", "networkPolicy.databaseCidrs={10.20.0.15/32}"],
    }

    def test_variantes_passam_no_kubeconform_strict(self):
        versao = os.environ.get("KUBECONFORM_K8S", "1.30.0")
        for nome, extra in self.VARIANTES.items():
            with self.subTest(variante=nome):
                saida, _ = _renderizar(*extra)
                with tempfile.NamedTemporaryFile("w", suffix=".yaml", delete=False) as f:
                    f.write(saida)
                try:
                    r = subprocess.run([KUBECONFORM, "-strict", "-summary", "-kubernetes-version", versao, f.name],
                                       capture_output=True, text=True)
                finally:
                    os.unlink(f.name)
                self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
                self.assertIn("Invalid: 0, Errors: 0", r.stdout)


if __name__ == "__main__":
    unittest.main()
