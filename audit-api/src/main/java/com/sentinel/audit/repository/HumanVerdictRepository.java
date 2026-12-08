package com.sentinel.audit.repository;

import com.sentinel.audit.model.HumanVerdict;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class HumanVerdictRepository implements PanacheRepository<HumanVerdict> {

    public Optional<HumanVerdict> findItem(String ruleId, String filePath, int lineNumber, String reviewer) {
        return find("ruleId = ?1 AND filePath = ?2 AND lineNumber = ?3 AND reviewer = ?4", ruleId, filePath, lineNumber, reviewer).firstResultOptional();
    }

    public List<HumanVerdict> findAllRecentFirst() {
        return list("ORDER BY decidedAt DESC, id DESC");
    }

    public List<HumanVerdict> findByRuleRecentFirst(String ruleId) {
        return list("ruleId = ?1 ORDER BY decidedAt DESC, id DESC", ruleId);
    }
}
