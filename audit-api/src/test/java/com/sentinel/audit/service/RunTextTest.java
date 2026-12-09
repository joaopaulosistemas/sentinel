package com.sentinel.audit.service;

import com.sentinel.audit.model.Finding;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Textos gravados da auditoria: cabem na coluna e a falha é descrita pela causa raiz, sem stack trace. */
class RunTextTest {

    @Test
    void descreveACausaRaizComONomeDaClasse() {
        Throwable error = new IllegalStateException("falhou a análise",
                new UncheckedIOException(new IOException("No space left on device")));

        assertEquals("IOException: No space left on device", RunText.describe(error));
    }

    @Test
    void semMensagemUsaONomeDaClasse() {
        assertEquals("NullPointerException: NullPointerException", RunText.describe(new NullPointerException()));
    }

    @Test
    void excecaoSemCausaDescreveElaMesma() {
        assertEquals("IllegalArgumentException: perfil inexistente",
                RunText.describe(new IllegalArgumentException("perfil inexistente")));
    }

    @Test
    void causasEmCicloNaoTravamADescricao() {
        // initCause só recusa a própria exceção como causa; um ciclo A -> B -> A é aceito pela JVM.
        RuntimeException a = new RuntimeException("a");
        IllegalStateException b = new IllegalStateException("b");
        a.initCause(b);
        b.initCause(a);

        String text = assertTimeoutPreemptively(Duration.ofSeconds(2), () -> RunText.describe(a));

        assertTrue(text.equals("RuntimeException: a") || text.equals("IllegalStateException: b"),
                "descreve uma das exceções do ciclo: " + text);
    }

    @Test
    void textoQueCabeNaoEMexido() {
        String value = "x".repeat(10);
        assertSame(value, RunText.truncate(value, 10));
        assertNull(RunText.truncate(null, 10));
    }

    @Test
    void textoLongoECortadoNoLimiteComReticencias() {
        String cut = RunText.truncate("x".repeat(11), 10);

        assertEquals(10, cut.length());
        assertEquals("xxxxxxx...", cut);
    }

    @Test
    void mensagemDeErroCabeNaColunaDeMilCaracteres() {
        String cut = RunText.error("e".repeat(5000));

        assertEquals(1000, cut.length());
        assertTrue(cut.endsWith("..."));
        assertEquals("curta", RunText.error("curta"));
    }

    @Test
    void cadaCampoDoAchadoCabeNaSuaColuna() {
        Finding f = new Finding();
        f.setTitle("t".repeat(600));
        f.setDescription("d".repeat(3000));
        f.setFilePath("p".repeat(1500));
        f.setCodeSnippet("s".repeat(2500));
        f.setCodeContext("c".repeat(5000));
        f.setRuleId("r".repeat(300));
        f.setToolSource("o".repeat(150));
        f.setCveId("v".repeat(60));

        RunText.fitColumns(f);

        assertEquals(500, f.getTitle().length());
        assertEquals(2000, f.getDescription().length());
        assertEquals(1000, f.getFilePath().length());
        assertEquals(2000, f.getCodeSnippet().length());
        assertEquals(4000, f.getCodeContext().length());
        assertEquals(255, f.getRuleId().length());
        assertEquals(100, f.getToolSource().length());
        assertEquals(50, f.getCveId().length());
    }

    @Test
    void motivoDaConfiancaERecomendacaoDaIaCabemNaColuna() {
        // confidence_reason varchar(300) e ai_recommendation varchar(2000): V1__baseline.sql e Finding.
        Finding f = new Finding();
        f.setConfidenceReason("m".repeat(400));
        f.setAiRecommendation("a".repeat(2500));

        RunText.fitColumns(f);

        assertEquals(300, f.getConfidenceReason().length());
        assertTrue(f.getConfidenceReason().endsWith("..."));
        assertEquals(2000, f.getAiRecommendation().length());
        assertTrue(f.getAiRecommendation().endsWith("..."));
    }

    @Test
    void motivoDaConfiancaCurtoOuNuloFicaComoEsta() {
        Finding f = new Finding();
        f.setConfidenceReason("arquivo de teste");

        RunText.fitColumns(f);

        assertEquals("arquivo de teste", f.getConfidenceReason());
        assertNull(f.getAiRecommendation());
    }

    @Test
    void achadoCurtoENuloFicamComoEstao() {
        Finding f = new Finding();
        f.setTitle("SQL injection");
        f.setCveId("CVE-2024-1234");

        RunText.fitColumns(f);

        assertEquals("SQL injection", f.getTitle());
        assertEquals("CVE-2024-1234", f.getCveId());
        assertNull(f.getDescription());
        assertNull(f.getCodeContext());
    }
}
