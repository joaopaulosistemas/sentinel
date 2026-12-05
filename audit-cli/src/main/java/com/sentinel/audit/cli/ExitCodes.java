package com.sentinel.audit.cli;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Códigos de saída do {@code sentinel-audit-cli}: o contrato com o pipeline.
 *
 * <p>Sem {@code --severity-exit-codes}, qualquer reprovação do gate sai com {@value #GATE_FAILED}
 * (comportamento de sempre). Com a opção, a reprovação por achados ({@code --fail-on} ou
 * {@code --fail-on-new}) sai com o código da severidade mais grave entre os achados que reprovaram,
 * para o pipeline decidir sem ler o log (por exemplo: bloquear só em {@value #CRITICAL}):
 *
 * <table>
 *   <caption>Códigos</caption>
 *   <tr><td>0</td><td>aprovado</td></tr>
 *   <tr><td>1</td><td>reprovado pela nota, pela queda da nota ou pela meta ISO (ou por achados, sem a opção)</td></tr>
 *   <tr><td>2</td><td>auditoria falhou, foi cancelada, ou erro de comunicação/argumento</td></tr>
 *   <tr><td>3</td><td>tempo esgotado esperando a auditoria</td></tr>
 *   <tr><td>4</td><td>resultado incompleto (algum analisador falhou) sem {@code --allow-incomplete}</td></tr>
 *   <tr><td>10/11/12/13</td><td>com {@code --severity-exit-codes}: o achado mais grave que reprovou é LOW/MEDIUM/HIGH/CRITICAL</td></tr>
 * </table>
 *
 * <p>Os códigos por severidade ficam acima de 9 para nunca colidirem com os de erro (2, 3, 4).
 */
final class ExitCodes {

    static final int OK = 0;
    static final int GATE_FAILED = 1;
    static final int ERROR = 2;
    static final int TIMEOUT = 3;
    static final int INCOMPLETE = 4;
    static final int LOW = 10;
    static final int MEDIUM = 11;
    static final int HIGH = 12;
    static final int CRITICAL = 13;

    private ExitCodes() {
    }

    /** Código de saída de uma reprovação por achado da severidade dada; severidade desconhecida cai em {@value #GATE_FAILED}. */
    static int forSeverity(String severity) {
        if (severity == null) {
            return GATE_FAILED;
        }
        return switch (severity) {
            case "CRITICAL" -> CRITICAL;
            case "HIGH" -> HIGH;
            case "MEDIUM" -> MEDIUM;
            case "LOW" -> LOW;
            default -> GATE_FAILED;
        };
    }

    /**
     * A severidade mais grave entre os achados que contam (nem sombra, nem suprimido) e que têm
     * severidade igual ou maior que {@code minimum}; {@code null} se nenhum reprova.
     */
    static String worstAtLeast(JsonNode findings, String minimum) {
        int min = AuditCli.severityRank(minimum);
        String worst = null;
        int worstRank = 0;
        if (findings != null) {
            for (JsonNode f : findings) {
                if (!AuditCli.counts(f)) {
                    continue;
                }
                String sev = f.path("severity").asText("");
                int rank = AuditCli.severityRank(sev);
                if (rank >= min && rank > worstRank) {
                    worst = sev;
                    worstRank = rank;
                }
            }
        }
        return worst;
    }

    /** A mais grave de duas severidades (qualquer uma pode ser {@code null}). */
    static String worse(String a, String b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return AuditCli.severityRank(b) > AuditCli.severityRank(a) ? b : a;
    }

    /** Frase curta que explica o código (vai para o comentário do PR). */
    static String describe(int code) {
        return switch (code) {
            case OK -> "aprovado";
            case GATE_FAILED -> "reprovado pelo gate";
            case ERROR -> "auditoria falhou ou foi cancelada";
            case TIMEOUT -> "tempo esgotado esperando a auditoria";
            case INCOMPLETE -> "resultado incompleto (algum analisador falhou)";
            case LOW -> "reprovado: o achado mais grave é LOW";
            case MEDIUM -> "reprovado: o achado mais grave é MEDIUM";
            case HIGH -> "reprovado: o achado mais grave é HIGH";
            case CRITICAL -> "reprovado: o achado mais grave é CRITICAL";
            default -> "código " + code;
        };
    }
}
