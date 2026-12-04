package com.sentinel.audit.service;

import com.sentinel.audit.insights.InsightsBuilder;
import com.sentinel.audit.insights.AuditInsights;
import com.sentinel.audit.insights.AuditContextData;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.sentinel.audit.config.JsonMappers;
import com.sentinel.audit.model.AuditRun;
import com.sentinel.audit.model.Confidence;
import com.sentinel.audit.model.Finding;
import com.sentinel.audit.repository.FindingRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import org.jboss.logging.Logger;

/** Monta a visão de auditoria completa de uma execução a partir dos findings e do contexto gravado. */
@ApplicationScoped
public class InsightsService {

    private static final Logger LOG = Logger.getLogger(InsightsService.class);
    private static final ObjectMapper MAPPER = JsonMappers.compativelComJackson2(JsonMapper.builder())
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    @Inject
    FindingRepository findingRepository;

    public AuditInsights forRun(AuditRun run) {
        // Achados de baixa confiança (teste, exemplo, falso positivo provável) não entram na leitura de prioridades.
        List<Finding> all = findingRepository.findByAuditRunId(run.getId());
        List<Finding> active = withoutLowConfidence(FindingLifecycleService.active(all));
        return InsightsBuilder.build(run.getSystem() == null ? null : run.getSystem().getName(), active,
                parseContext(run.getContextJson()));
    }

    private static List<Finding> withoutLowConfidence(List<Finding> findings) {
        return findings.stream().filter(f -> f.getConfidence() != Confidence.LOW).toList();
    }

    /** Contexto ilegível ou ausente (auditoria antiga) vira {@code null}: os insights saem só com os findings. */
    public static AuditContextData parseContext(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, AuditContextData.class);
        } catch (Exception e) {
            LOG.warnf("Contexto da auditoria ilegível: %s", e.getMessage());
            return null;
        }
    }
}
