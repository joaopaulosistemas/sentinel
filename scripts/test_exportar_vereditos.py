import importlib.util, json, pathlib, tempfile, unittest

_spec = importlib.util.spec_from_file_location("exportar_vereditos", pathlib.Path(__file__).with_name("exportar-vereditos.py"))
ev = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(ev)


def r(rule, tp, fp, unsure=0):
    return {"ruleId": rule, "total": tp + fp + unsure, "truePositive": tp, "falsePositive": fp, "unsure": unsure, "falsePositiveRate": 0}


class MontarTest(unittest.TestCase):
    def test_taxa_ignora_duvida_e_ordena_pela_maior(self):
        d = ev.montar([r("b", 3, 1, 4), r("a", 0, 2)])
        self.assertEqual([x["ruleId"] for x in d["regras"]], ["a", "b"])
        self.assertEqual(d["regras"][1]["taxaNaoProcede"], 0.25)
        self.assertEqual(d["regras"][1]["duvida"], 4)

    def test_so_duvida_nao_tem_taxa_e_fica_por_ultimo(self):
        d = ev.montar([r("duvida", 0, 0, 3), r("x", 1, 1)])
        self.assertEqual([x["ruleId"] for x in d["regras"]], ["x", "duvida"])
        self.assertIsNone(d["regras"][1]["taxaNaoProcede"])

    def test_revisar_exige_minimo_de_conferidos_e_taxa(self):
        d = ev.montar([r("poucos", 0, 4), r("muitos-ruins", 2, 3), r("muitos-bons", 5, 1)])
        self.assertEqual(d["revisar"], ["muitos-ruins"])

    def test_resumo_malformado_e_recusado(self):
        with self.assertRaises(ValueError):
            ev.montar({"nao": "lista"})
        with self.assertRaises(ValueError):
            ev.montar([{"ruleId": "x"}])

    def test_mesmas_entradas_mesmos_bytes(self):
        a = [r("a", 1, 1), r("b", 2, 0)]
        self.assertEqual(ev.texto(ev.montar(a)), ev.texto(ev.montar(list(a))))


class ValidarTest(unittest.TestCase):
    def test_saida_do_montar_e_valida(self):
        self.assertEqual(ev.validar(ev.montar([r("a", 1, 4)])), [])

    def test_aponta_problemas(self):
        self.assertTrue(ev.validar([]))
        self.assertIn("versao deve ser 1", ev.validar({"versao": 2, "regras": [], "revisar": []}))
        dup = {"versao": 1, "regras": [{"ruleId": "a"}, {"ruleId": "a"}], "revisar": []}
        self.assertIn("ruleId repetido em regras", ev.validar(dup))
        self.assertTrue(ev.validar({"versao": 1, "regras": [{"ruleId": "a"}], "revisar": ["fora"]}))


class MainTest(unittest.TestCase):
    def test_de_arquivo_grava_e_check_aceita(self):
        with tempfile.TemporaryDirectory() as t:
            t = pathlib.Path(t)
            (t / "resumo.json").write_text(json.dumps([r("a", 1, 5)]), encoding="utf-8")
            self.assertEqual(ev.main(["--de-arquivo", str(t / "resumo.json"), "--saida", str(t / "out.json")]), 0)
            self.assertEqual(json.loads((t / "out.json").read_text(encoding="utf-8"))["revisar"], ["a"])
            self.assertEqual(ev.main(["--check", str(t / "out.json")]), 0)
            (t / "ruim.json").write_text("{}", encoding="utf-8")
            self.assertEqual(ev.main(["--check", str(t / "ruim.json")]), 1)
            self.assertEqual(ev.main(["--check", str(t / "nao-existe.json")]), 1)


if __name__ == "__main__":
    unittest.main()
