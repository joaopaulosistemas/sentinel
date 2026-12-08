package com.sentinel.audit.resource;

import com.sentinel.audit.dto.HumanVerdictRequest;
import com.sentinel.audit.dto.HumanVerdictResponse;
import com.sentinel.audit.model.HumanVerdict;
import com.sentinel.audit.model.VerdictKind;
import com.sentinel.audit.service.HumanVerdictService;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class HumanVerdictResourceTest {

    static class Fake extends HumanVerdictService {
        String listedRule = "nunca chamado";
        String removed;

        @Override
        public void remove(String ruleId, String filePath, int lineNumber, String reviewer) {
            removed = ruleId + "|" + filePath + "|" + lineNumber + "|" + reviewer;
        }

        @Override
        public HumanVerdict save(HumanVerdictRequest r) {
            HumanVerdict h = new HumanVerdict();
            h.setId(7L);
            h.setRuleId(r.ruleId());
            h.setFilePath(r.filePath());
            h.setLineNumber(r.lineNumber());
            h.setReviewer(r.reviewer());
            h.setVerdict(r.verdict());
            h.setDecidedAt(LocalDateTime.of(2026, 12, 7, 22, 0));
            return h;
        }

        @Override
        public List<HumanVerdict> list(String ruleId) {
            listedRule = ruleId;
            return List.of();
        }
    }

    private static HumanVerdictResource resource(Fake fake) {
        HumanVerdictResource r = new HumanVerdictResource();
        r.service = fake;
        return r;
    }

    @Test
    void registrar_devolveOVereditoGravado() {
        HumanVerdictResponse out = resource(new Fake()).save(new HumanVerdictRequest("sentinel-ts-var", "src/a.ts", 3, "maria", VerdictKind.FALSE_POSITIVE, null));
        assertEquals(7L, out.id());
        assertEquals("sentinel-ts-var", out.ruleId());
        assertEquals(3, out.lineNumber());
        assertEquals(VerdictKind.FALSE_POSITIVE, out.verdict());
        assertNull(out.note());
    }

    @Test
    void apagar_repassaOAchadoEResponde204() {
        Fake fake = new Fake();
        jakarta.ws.rs.core.Response out = resource(fake).delete("sentinel-ts-var", "acme/loja/a.ts", 3, "maria");
        assertEquals(204, out.getStatus());
        assertEquals("sentinel-ts-var|acme/loja/a.ts|3|maria", fake.removed);
    }

    @Test
    void listar_repassaOFiltroDeRegra() {
        Fake fake = new Fake();
        assertEquals(0, resource(fake).list("sentinel-ts-var").size());
        assertEquals("sentinel-ts-var", fake.listedRule);
    }
}
