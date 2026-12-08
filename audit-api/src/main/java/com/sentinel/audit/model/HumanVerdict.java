package com.sentinel.audit.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDateTime;

/**
 * Veredito de uma pessoa sobre um achado conferido por amostragem (tela Revisão humana). Uma linha por
 * (regra, arquivo, linha, quem conferiu): quem muda de ideia atualiza a própria linha. Não altera achados nem supressões;
 * serve para medir a taxa de falso positivo conferido por regra e a concordância com o veredito do agente.
 */
@Entity
@Table(name = "human_verdict",
        uniqueConstraints = @UniqueConstraint(name = "uk_human_verdict_item", columnNames = {"rule_id", "file_path", "line_number", "reviewer"}))
public class HumanVerdict {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "human_verdict_seq")
    @SequenceGenerator(name = "human_verdict_seq", sequenceName = "human_verdict_seq", allocationSize = 1)
    private Long id;

    @Column(name = "rule_id", nullable = false, length = 255)
    private String ruleId;

    @Column(name = "file_path", nullable = false, length = 1000)
    private String filePath;

    @Column(name = "line_number", nullable = false)
    private int lineNumber;

    @Column(nullable = false, length = 255)
    private String reviewer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private VerdictKind verdict;

    @Column(length = 1000)
    private String note;

    @Column(name = "decided_at", nullable = false)
    private LocalDateTime decidedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getRuleId() { return ruleId; }
    public void setRuleId(String ruleId) { this.ruleId = ruleId; }
    public String getFilePath() { return filePath; }
    public void setFilePath(String filePath) { this.filePath = filePath; }
    public int getLineNumber() { return lineNumber; }
    public void setLineNumber(int lineNumber) { this.lineNumber = lineNumber; }
    public String getReviewer() { return reviewer; }
    public void setReviewer(String reviewer) { this.reviewer = reviewer; }
    public VerdictKind getVerdict() { return verdict; }
    public void setVerdict(VerdictKind verdict) { this.verdict = verdict; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public LocalDateTime getDecidedAt() { return decidedAt; }
    public void setDecidedAt(LocalDateTime decidedAt) { this.decidedAt = decidedAt; }
}
