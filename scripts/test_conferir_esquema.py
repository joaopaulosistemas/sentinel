"""Testes de scripts/conferir-esquema.py: a coluna acrescentada por uma migração depois do V1 conta como parte do esquema."""
import importlib.util
import os
import re
import unittest

RAIZ = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
_spec = importlib.util.spec_from_file_location("conferir_esquema", os.path.join(RAIZ, "scripts", "conferir-esquema.py"))
esquema = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(esquema)

V1 = {"CREATE TABLE public.audit_run ( id bigint NOT NULL, branch character varying(255) )",
      "CREATE TABLE public.system ( id bigint NOT NULL )"}


class ColunaNovaTest(unittest.TestCase):
    def test_coluna_entra_no_create_table_da_tabela_certa(self):
        saida = esquema._aplica_coluna(V1, "ALTER TABLE public.audit_run ADD COLUMN disabled_sides varchar(20)")
        self.assertIn("CREATE TABLE public.audit_run ( branch character varying(255), disabled_sides character varying(20), id bigint NOT NULL )", saida)
        self.assertIn("CREATE TABLE public.system ( id bigint NOT NULL )", saida)

    def test_comando_que_nao_e_add_column_nao_muda_nada(self):
        self.assertEqual(V1, esquema._aplica_coluna(V1, "DROP INDEX idx_x"))

    def test_add_column_if_not_exists_dos_bancos_antigos_nao_entra(self):
        for comando in ("ALTER TABLE public.audit_run ADD COLUMN IF NOT EXISTS x text",
                        "ALTER TABLE public.audit_run ADD COLUMN IF NOT EXISTS x text, ADD COLUMN IF NOT EXISTS y text"):
            self.assertEqual(V1, esquema._aplica_coluna(V1, comando))

    def test_migracoes_reais_v2_a_v8_so_acrescentam_as_colunas_do_v6_ao_v8(self):
        v1 = esquema.comandos(os.path.join(RAIZ, "audit-api/src/main/resources/db/migration/V1__baseline.sql"))
        depois = v1
        for nome in sorted(os.listdir(os.path.join(RAIZ, "audit-api/src/main/resources/db/migration")))[1:]:
            for c in esquema.comandos(os.path.join(RAIZ, "audit-api/src/main/resources/db/migration", nome)):
                depois = esquema._aplica_coluna(depois, c)
        novos = depois - v1
        # audit_run (V6), finding (V7), review_suggestion, rule_proposal e pending_action (V8)
        self.assertEqual(5, len(novos))
        self.assertTrue(any("disabled_sides character varying(20)" in c for c in novos))
        self.assertTrue(any("code_context character varying(4000)" in c and "code_context_start integer" in c for c in novos))
        for coluna in ("decided_at timestamp(6) with time zone", "previous_stage character varying(20)",
                       "result_suppression_id bigint", "undone_at timestamp(6) with time zone"):
            self.assertTrue(any(coluna in c for c in novos), coluna)

    def test_comandos_em_ordem_mantem_a_ordem_do_arquivo(self):
        sql = os.path.join(RAIZ, "audit-api/src/main/resources/db/migration/V7__contexto_do_codigo_no_achado.sql")
        ordem = esquema.comandos_em_ordem(sql)
        self.assertEqual(["code_context", "code_context_start"], [re.search(r"ADD COLUMN (\w+)", c).group(1) for c in ordem])

    def test_ordem_das_colunas_nao_conta(self):
        a = esquema._normaliza("CREATE TABLE public.t ( id bigint NOT NULL, b text, a character varying(5) )")
        b = esquema._normaliza("CREATE TABLE public.t ( id bigint NOT NULL, a character varying(5), b text )")
        self.assertEqual(a, b)
        c = esquema._normaliza("CREATE TABLE public.t ( id bigint NOT NULL, a character varying(5) )")
        self.assertEqual(a, esquema._aplica_coluna({c}, "ALTER TABLE public.t ADD COLUMN b text").pop())

    def test_migracao_v6_real_bate_com_o_formato_do_pg_dump(self):
        sql = os.path.join(RAIZ, "audit-api/src/main/resources/db/migration/V6__lados_desligados_na_auditoria.sql")
        comandos = esquema.comandos(sql)
        self.assertEqual(1, len(comandos))
        saida = esquema._aplica_coluna(V1, next(iter(comandos)))
        self.assertTrue(any("disabled_sides character varying(20)" in c for c in saida))


if __name__ == "__main__":
    unittest.main()


class ObjetoNovoTest(unittest.TestCase):
    def test_tabela_sequencia_e_restricao_novas_entram_no_esquema(self):
        v1 = set()
        for c in ("CREATE SEQUENCE public.human_verdict_seq START WITH 1 INCREMENT BY 1",
                  "CREATE TABLE public.human_verdict ( id bigint NOT NULL )",
                  "ALTER TABLE ONLY public.human_verdict ADD CONSTRAINT human_verdict_pkey PRIMARY KEY (id)"):
            v1 = esquema._aplica_objeto_novo(v1, c)
        self.assertEqual(3, len(v1))

    def test_if_not_exists_dos_bancos_antigos_nao_entra(self):
        self.assertEqual(set(), esquema._aplica_objeto_novo(set(), "CREATE SEQUENCE IF NOT EXISTS public.finding_seq START WITH 1"))
        self.assertEqual(set(), esquema._aplica_objeto_novo(set(), "CREATE TABLE IF NOT EXISTS public.x ( id bigint )"))

    def test_alter_table_only_sem_add_constraint_e_outros_comandos_nao_entram(self):
        for c in ("ALTER TABLE ONLY public.t ALTER COLUMN id SET DEFAULT 1", "DROP INDEX idx_x", "ALTER TABLE public.t ADD COLUMN c text"):
            self.assertEqual(set(), esquema._aplica_objeto_novo(set(), c))

    def test_migracao_com_bloco_do_e_de_banco_antigo(self):
        import tempfile
        with tempfile.TemporaryDirectory() as d:
            com, sem = os.path.join(d, "a.sql"), os.path.join(d, "b.sql")
            open(com, "w", encoding="utf-8").write("DO $$ BEGIN\n  CREATE TABLE public.x (id bigint);\nEND $$;\n")
            open(sem, "w", encoding="utf-8").write("CREATE TABLE public.x (id bigint);\n")
            self.assertTrue(esquema._migracao_de_banco_antigo(com))
            self.assertFalse(esquema._migracao_de_banco_antigo(sem))

    def test_v9_cria_a_tabela_de_vereditos(self):
        pasta = os.path.join(RAIZ, "audit-api", "src", "main", "resources", "db", "migration")
        v9 = next(f for f in os.listdir(pasta) if f.startswith("V9__"))
        v1 = set()
        for c in esquema.comandos_em_ordem(os.path.join(pasta, v9)):
            v1 = esquema._aplica_objeto_novo(v1, c)
        self.assertEqual(4, len(v1))
        self.assertTrue(any(c.startswith("CREATE TABLE public.human_verdict ") for c in v1))
