package com.sentinel.audit.repository;

import com.sentinel.audit.model.FindingSuppression;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@ApplicationScoped
public class FindingSuppressionRepository implements PanacheRepository<FindingSuppression> {

    public List<FindingSuppression> findBySystemId(Long systemId) {
        return list("system.id = ?1 ORDER BY createdAt DESC", systemId);
    }

    /**
     * Supressões de vários sistemas numa consulta só, agrupadas pelo id do sistema. Dentro de cada sistema
     * a ordem é a de {@link #findBySystemId} (mais recentes primeiro). Sistema sem supressão não aparece no mapa.
     */
    public Map<Long, List<FindingSuppression>> findBySystemIds(Collection<Long> systemIds) {
        Map<Long, List<FindingSuppression>> result = new HashMap<>();
        if (systemIds.isEmpty()) {
            return result;
        }
        for (FindingSuppression s : list("system.id IN ?1 ORDER BY createdAt DESC", systemIds)) {
            result.computeIfAbsent(s.getSystem().getId(), k -> new java.util.ArrayList<>()).add(s);
        }
        return result;
    }

    public Optional<FindingSuppression> findBySystemAndFingerprint(Long systemId, String fingerprint) {
        return find("system.id = ?1 AND fingerprint = ?2", systemId, fingerprint).firstResultOptional();
    }

    /** Supressões ainda válidas (sem prazo ou com prazo no futuro). */
    public List<FindingSuppression> findActiveBySystemId(Long systemId, LocalDateTime now) {
        return list("system.id = ?1 AND (expiresAt IS NULL OR expiresAt > ?2)", systemId, now);
    }
}
