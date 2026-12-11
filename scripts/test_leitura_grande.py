"""Hook de leitura direcionada (.claude/hooks/leitura_grande.py): decisões, registro e relatório.

Rodar: python3 -m unittest scripts/test_leitura_grande.py
"""
import importlib.util
import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

RAIZ_REPO = Path(__file__).resolve().parents[1]
HOOK = RAIZ_REPO / ".claude/hooks/leitura_grande.py"


def _carregar():
    spec = importlib.util.spec_from_file_location("leitura_grande_teste", HOOK)
    modulo = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(modulo)
    return modulo


lg = _carregar()


class BaseHook(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.raiz = Path(self.tmp.name)
        self.config = dict(lg.CONFIG_PADRAO, modo="bloquear", pasta_registro="estado/leituras",
                           proibidos=["*audit-rules/calibracao/*", "package-lock.json"],
                           dicas={"estado/quadro.json": "Prefira a CLI do quadro."})

    def tearDown(self):
        self.tmp.cleanup()

    def arquivo(self, rel: str, linhas: int) -> Path:
        caminho = self.raiz / rel
        caminho.parent.mkdir(parents=True, exist_ok=True)
        caminho.write_text("".join(f"linha {i}\n" for i in range(linhas)), encoding="utf-8")
        return caminho

    def read(self, rel: str, **extra):
        return lg.decidir_read({"file_path": str(self.raiz / rel), **extra}, self.raiz, self.config)

    def bash(self, comando: str):
        return lg.decidir_bash({"command": comando}, self.raiz, self.raiz, self.config)


class TestRead(BaseHook):
    def test_limite_exato_libera_e_uma_linha_a_mais_nega(self):
        self.arquivo("a.java", 350)
        self.arquivo("b.java", 351)
        self.assertFalse(self.read("a.java").negar)
        decisao = self.read("b.java")
        self.assertTrue(decisao.negar)
        self.assertIn("351 linhas", decisao.motivo)
        self.assertIn("offset", decisao.motivo)

    def test_trecho_com_limit_libera_e_limit_grande_nega(self):
        self.arquivo("g.java", 5000)
        self.assertFalse(self.read("g.java", offset=1200, limit=200).negar)
        self.assertTrue(self.read("g.java", offset=1, limit=2000).negar)

    def test_offset_sem_limit_no_fim_do_arquivo_libera(self):
        self.arquivo("g.java", 5000)
        self.assertFalse(self.read("g.java", offset=4801).negar)
        self.assertTrue(self.read("g.java", offset=10).negar)

    def test_caminho_proibido_nega_mesmo_com_trecho(self):
        self.arquivo("trabalho/L-001/audit-rules/calibracao/conjuntos.json", 10)
        self.arquivo("audit-dashboard/package-lock.json", 10)
        self.assertTrue(self.read("trabalho/L-001/audit-rules/calibracao/conjuntos.json", offset=1, limit=5).negar)
        self.assertTrue(self.read("audit-dashboard/package-lock.json").negar)

    def test_lista_de_leitura_inteira_libera_arquivo_grande(self):
        self.arquivo("CLAUDE.md", 900)
        self.arquivo(".claude/agents/cabeca.md", 900)
        self.arquivo("trabalho/L-002/.claude/skills/x/SKILL.md", 900)
        for rel in ("CLAUDE.md", ".claude/agents/cabeca.md", "trabalho/L-002/.claude/skills/x/SKILL.md"):
            self.assertFalse(self.read(rel).negar, rel)

    def test_nao_texto_e_inexistente_liberam(self):
        (self.raiz / "tela.png").write_bytes(b"\n" * 5000)
        self.assertFalse(self.read("tela.png").negar)
        self.assertFalse(self.read("nao-existe.java").negar)
        self.assertFalse(lg.decidir_read({}, self.raiz, self.config).negar)

    def test_dica_do_arquivo_entra_na_mensagem(self):
        self.arquivo("estado/quadro.json", 4000)
        self.assertIn("Prefira a CLI do quadro.", self.read("estado/quadro.json").motivo)

    def test_conta_ultima_linha_sem_quebra(self):
        caminho = self.raiz / "x.txt"
        caminho.write_text("a\nb\nc", encoding="utf-8")
        self.assertEqual(lg.contar_linhas(caminho), 3)
        self.assertEqual(lg.contar_linhas(self.raiz / "vazio"), None)


class TestBash(BaseHook):
    def setUp(self):
        super().setUp()
        self.arquivo("grande.java", 2000)
        self.arquivo("pequeno.java", 20)

    def test_cat_de_arquivo_grande_nega(self):
        self.assertTrue(self.bash("cat grande.java").negar)
        self.assertTrue(self.bash("cd . && cat -n grande.java").negar)
        self.assertTrue(self.bash("less grande.java").negar)
        self.assertTrue(self.bash("cat grande.java 2>&1").negar)
        self.assertTrue(self.bash("cat grande.java 2>/dev/null").negar)

    def test_saida_filtrada_ou_redirecionada_libera(self):
        for comando in ("cat grande.java | grep x", "cat grande.java | wc -l", "cat grande.java > /tmp/copia",
                        "cat pequeno.java", "git diff", "python -m enxame quadro listar", "LANG=C grep -n x grande.java"):
            self.assertFalse(self.bash(comando).negar, comando)

    def test_head_tail_e_sed_por_janela(self):
        self.assertFalse(self.bash("head -n 50 grande.java").negar)
        self.assertFalse(self.bash("head grande.java").negar)
        self.assertFalse(self.bash("tail -n 200 grande.java").negar)
        self.assertTrue(self.bash("head -n 1500 grande.java").negar)
        self.assertTrue(self.bash("head -1500 grande.java").negar)
        self.assertTrue(self.bash("tail -n +1 grande.java").negar)
        self.assertFalse(self.bash("tail -n +1900 grande.java").negar)
        self.assertTrue(self.bash("sed -n '1,500p' grande.java").negar)
        self.assertFalse(self.bash("sed -n '100,250p' grande.java").negar)
        self.assertFalse(self.bash("sed -i 's/a/b/' grande.java").negar)

    def test_comando_que_nao_da_para_separar_libera_e_marca(self):
        decisao = self.bash("cat $(ls *.java)")
        self.assertFalse(decisao.negar)
        self.assertTrue(decisao.nao_analisado)
        self.assertTrue(self.bash("cat 'aspas sem fim").nao_analisado)

    def test_registro_guarda_so_o_nome_dos_programas(self):
        self.assertEqual(lg.nomes_dos_programas("GH_TOKEN=segredo gh api x | jq .a && cat f"), "gh | jq ; cat")


class TestEventos(BaseHook):
    def evento(self, **campos):
        return {"session_id": "s1", "cwd": str(self.raiz), **campos}

    def setUp(self):
        super().setUp()
        os.environ["CLAUDE_PROJECT_DIR"] = str(self.raiz)
        self.arquivo("grande.java", 2000)

    def tearDown(self):
        os.environ.pop("CLAUDE_PROJECT_DIR", None)
        super().tearDown()

    def registros(self):
        return lg.ler_registros(self.raiz / "estado/leituras", None, None)

    def test_modo_bloquear_devolve_negacao_e_registra(self):
        saida = lg.evento_pre(self.evento(tool_name="Read", tool_input={"file_path": str(self.raiz / "grande.java")}), self.config)
        corpo = json.loads(saida)["hookSpecificOutput"]
        self.assertEqual(corpo["permissionDecision"], "deny")
        self.assertIn("2000 linhas", corpo["permissionDecisionReason"])
        self.assertEqual(self.registros()[0]["decisao"], "negado")

    def test_modo_observar_nunca_nega_mas_registra(self):
        self.config["modo"] = "observar"
        saida = lg.evento_pre(self.evento(tool_name="Bash", tool_input={"command": "cat grande.java"}), self.config)
        self.assertIsNone(saida)
        self.assertEqual(self.registros()[0]["decisao"], "teria_negado")

    def test_outras_ferramentas_passam_direto(self):
        self.assertIsNone(lg.evento_pre(self.evento(tool_name="Edit", tool_input={}), self.config))
        self.assertEqual(self.registros(), [])

    def test_pos_registra_tamanho_e_fim_soma_tokens_sem_contar_resposta_repetida(self):
        lg.evento_pos(self.evento(tool_name="Read", tool_input={"file_path": "a.java"}, tool_response={"file": {"content": "x" * 100}}),
                      self.config)
        transcricao = self.raiz / "t.jsonl"
        uso = {"input_tokens": 10, "output_tokens": 5, "cache_read_input_tokens": 100, "cache_creation_input_tokens": 1}
        transcricao.write_text("\n".join(json.dumps(x) for x in [
            {"type": "user", "message": {"role": "user", "content": "oi"}},
            {"type": "assistant", "message": {"id": "m1", "usage": uso}},
            {"type": "assistant", "message": {"id": "m1", "usage": uso}},
            {"type": "assistant", "message": {"id": "m2", "usage": uso}},
            "linha que não é json",
        ]) + "\n", encoding="utf-8")
        lg.evento_fim(self.evento(transcript_path=str(transcricao), reason="other"), self.config)
        uso_reg, sessao = self.registros()
        self.assertGreater(uso_reg["caracteres"], 100)
        self.assertEqual(sessao["tokens"]["input_tokens"], 20)
        self.assertEqual(sessao["tokens"]["respostas"], 2)

    def test_resumo_calcula_mediana_negadas_e_releituras(self):
        registros = [
            {"ts": "2026-12-01T10:00:00", "evento": "sessao", "sessao": "a", "tokens": {"input_tokens": 100}},
            {"ts": "2026-12-02T10:00:00", "evento": "sessao", "sessao": "b", "tokens": {"input_tokens": 300, "output_tokens": 100}},
            {"ts": "2026-12-02T10:00:00", "evento": "decisao", "decisao": "teria_negado"},
            {"ts": "2026-12-02T10:00:00", "evento": "uso", "sessao": "b", "ferramenta": "Read", "alvo": "x.java", "caracteres": 40},
            {"ts": "2026-12-02T10:00:01", "evento": "uso", "sessao": "b", "ferramenta": "Read", "alvo": "x.java", "caracteres": 40},
            {"ts": "2026-12-02T10:00:02", "evento": "uso", "sessao": "b", "ferramenta": "Bash", "alvo": "git", "caracteres": 20},
        ]
        resumo = lg.resumir(registros)
        self.assertEqual(resumo["tokens_mediana_por_sessao"], 250)
        self.assertEqual(resumo["teriam_sido_negadas"], 1)
        self.assertEqual(resumo["releituras"], 1)
        self.assertEqual(resumo["caracteres_por_ferramenta"], {"Read": 80, "Bash": 20})
        self.assertEqual(resumo["tokens_estimados_de_leitura"], 25)


class TestComoOClaudeCodeChama(unittest.TestCase):
    """Roda o script de verdade, com o JSON na entrada padrão, numa cópia do hook em pasta temporária."""

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.raiz = Path(self.tmp.name)
        pasta = self.raiz / ".claude/hooks"
        pasta.mkdir(parents=True)
        shutil.copy(HOOK, pasta / "leitura_grande.py")
        self.config = pasta / "leitura_grande.json"
        self.config.write_text(json.dumps({"modo": "bloquear", "pasta_registro": "reg"}), encoding="utf-8")
        (self.raiz / "grande.ts").write_text("x\n" * 800, encoding="utf-8")

    def tearDown(self):
        self.tmp.cleanup()

    def rodar(self, sub: str, entrada: str) -> subprocess.CompletedProcess:
        env = dict(os.environ, CLAUDE_PROJECT_DIR=str(self.raiz))
        return subprocess.run([sys.executable, "-I", str(self.raiz / ".claude/hooks/leitura_grande.py"), sub],
                              input=entrada, capture_output=True, text=True, env=env, timeout=30)

    def test_nega_com_json_de_saida(self):
        r = self.rodar("pre", json.dumps({"tool_name": "Read", "tool_input": {"file_path": str(self.raiz / "grande.ts")}}))
        self.assertEqual(r.returncode, 0)
        self.assertEqual(json.loads(r.stdout)["hookSpecificOutput"]["permissionDecision"], "deny")

    def test_entrada_quebrada_ou_config_invalida_libera_sem_derrubar(self):
        r = self.rodar("pre", "{isto não é json")
        self.assertEqual((r.returncode, r.stdout), (0, ""))
        self.config.write_text("{quebrado", encoding="utf-8")
        r = self.rodar("pre", json.dumps({"tool_name": "Read", "tool_input": {"file_path": str(self.raiz / "grande.ts")}}))
        self.assertEqual((r.returncode, r.stdout), (0, ""))


class TestConfigDoRepositorio(unittest.TestCase):
    def test_config_e_settings_do_repositorio_sao_validos(self):
        config = json.loads((HOOK.parent / "leitura_grande.json").read_text(encoding="utf-8"))
        self.assertIn(config["modo"], ("observar", "bloquear"))
        settings = json.loads((RAIZ_REPO / ".claude/settings.json").read_text(encoding="utf-8"))
        comandos = [h["command"] for grupo in settings["hooks"].values() for item in grupo for h in item["hooks"]]
        self.assertTrue(all("leitura_grande.py" in c for c in comandos))
        self.assertEqual(sorted(c.rsplit(" ", 1)[1] for c in comandos), ["fim", "pos", "pre"])

    def test_config_do_sentinel_proibe_gerados_e_deixa_ler_o_resto_em_trecho(self):
        config = dict(lg.CONFIG_PADRAO, **json.loads((HOOK.parent / "leitura_grande.json").read_text(encoding="utf-8")))
        config["modo"] = "bloquear"
        with tempfile.TemporaryDirectory() as tmp:
            raiz = Path(tmp)
            for rel in ("docs/figma/html/tela.html", "audit-dashboard/src/pages/RevisaoHumana/dados.gerados.json",
                        "audit-dashboard/package-lock.json", "docs/evolucao/LOG.md", "audit-rules/calibracao/conjuntos.json"):
                (raiz / rel).parent.mkdir(parents=True, exist_ok=True)
                (raiz / rel).write_text("x\n" * 2000, encoding="utf-8")

            def decidir(rel, **extra):
                return lg.decidir_read({"file_path": str(raiz / rel), **extra}, raiz, config)

            self.assertTrue(decidir("docs/figma/html/tela.html", offset=1, limit=50).negar)
            self.assertTrue(decidir("audit-dashboard/src/pages/RevisaoHumana/dados.gerados.json", offset=1, limit=50).negar)
            self.assertTrue(decidir("audit-dashboard/package-lock.json", offset=1, limit=50).negar)
            self.assertIn("últimas 200 linhas", decidir("docs/evolucao/LOG.md").motivo)
            self.assertFalse(decidir("docs/evolucao/LOG.md", offset=1801, limit=200).negar)
            # o ciclo lê os gabaritos de treino: calibração não é proibida aqui, só limitada a trecho
            self.assertFalse(decidir("audit-rules/calibracao/conjuntos.json", offset=1, limit=100).negar)


if __name__ == "__main__":
    unittest.main()
