package com.sentinel.audit.mcp;

import com.sentinel.audit.events.SystemRemoval;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Portão do MCP: guarda a chave de cada sistema (só o hash), diz quais ferramentas estão liberadas e registra
 * cada chamada. Quem passa por aqui já é um cliente com a chave certa do sistema certo.
 */
@ApplicationScoped
public class McpGateService {

    private static final int API_KEY_BYTES = 32;
    /** Cada byte vira dois caracteres hexadecimais. */
    private static final int API_KEY_HEX_CHARS = API_KEY_BYTES * 2;
    /** Caracteres aleatórios mostrados depois do prefixo fixo da chave. */
    private static final int PUBLIC_PREFIX_RANDOM_CHARS = 6;
    private static final int LOG_DETAIL_MAX_CHARS = 300;
    private static final int MAX_RECENT_LOGS = 200;


    private static final SecureRandom RANDOM = new SecureRandom();
    /** Prefixo público que identifica uma chave do Sentinel (mostrado na tela); não é segredo, o segredo é o resto da chave. */
    private static final String PUBLIC_PREFIX = "snt_";

    @Inject
    McpAccessRepository accessRepository;

    @Inject
    McpCallLogRepository logRepository;

    /** Chave recém-criada: o texto completo só existe neste retorno. */
    public record IssuedKey(String key, String prefix) {}

    /** Chave nova, longa e aleatória. */
    static String newKey() {
        byte[] raw = new byte[API_KEY_BYTES];
        RANDOM.nextBytes(raw);
        return PUBLIC_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    static final String REFUSED_UNSET = "nenhuma chave gerada";
    static final String REFUSED_ABSENT = "chamada sem chave";
    static final String REFUSED_MISMATCH = "chave diferente da vigente";
    static final String REFUSED_DISABLED = "acesso desligado";

    static String hash(String key) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(API_KEY_HEX_CHARS);
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public McpAccess find(Long systemId) {
        return accessRepository.findBySystemId(systemId);
    }

    /** A chave apresentada vale para este acesso? Só se estiver ligado e tiver chave. */
    public boolean accepts(McpAccess access, String presentedKey) {
        if (access == null || !access.isEnabled() || access.getKeyHash() == null || presentedKey == null || presentedKey.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                hash(presentedKey.trim()).getBytes(StandardCharsets.UTF_8),
                access.getKeyHash().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Por que uma chamada a um sistema que existe foi recusada, em palavras que a tela mostra como estão.
     * A ordem vai do que a pessoa corrige primeiro ao que corrige depois: sem chave gerada, sem chave no
     * cabeçalho, chave que não é a vigente e, só então, acesso desligado.
     */
    static String refusalReason(McpAccess access, String presentedKey) {
        if (access == null || access.getKeyHash() == null) {
            return REFUSED_UNSET;
        }
        if (presentedKey == null || presentedKey.isBlank()) {
            return REFUSED_ABSENT;
        }
        boolean sameKey = MessageDigest.isEqual(
                hash(presentedKey.trim()).getBytes(StandardCharsets.UTF_8),
                access.getKeyHash().getBytes(StandardCharsets.UTF_8));
        if (!sameKey) {
            return REFUSED_MISMATCH;
        }
        return REFUSED_DISABLED;
    }

    /** Gera uma chave nova (a anterior deixa de valer). O acesso continua como estava: ligar é outro passo. */
    @Transactional
    public IssuedKey issueKey(Long systemId) {
        McpAccess access = accessFor(systemId);
        String key = newKey();
        access.setKeyHash(hash(key));
        access.setKeyPrefix(key.substring(0, PUBLIC_PREFIX.length() + PUBLIC_PREFIX_RANDOM_CHARS));
        access.setKeyCreatedAt(LocalDateTime.now());
        return new IssuedKey(key, access.getKeyPrefix());
    }

    /** Apaga a chave e desliga o acesso. */
    @Transactional
    public void revokeKey(Long systemId) {
        McpAccess access = accessRepository.findBySystemId(systemId);
        if (access != null) {
            access.setKeyHash(null);
            access.setKeyPrefix(null);
            access.setKeyCreatedAt(null);
            access.setEnabled(false);
        }
    }

    /** Ferramentas liberadas: as escolhidas, ou todas as de leitura se nada foi escolhido. */
    public List<McpTool> enabledTools(McpAccess access) {
        if (access == null || access.getTools() == null || access.getTools().isBlank()) {
            return Arrays.stream(McpTool.values()).filter(t -> !t.writes()).toList();
        }
        Set<String> chosen = Arrays.stream(access.getTools().split(",")).map(String::trim).collect(Collectors.toSet());
        // As que gravam só entram quando a pessoa as escolheu de propósito.
        return Arrays.stream(McpTool.values()).filter(t -> chosen.contains(t.wire())).toList();
    }

    /**
     * Guarda o que a pessoa escolheu. Campos nulos não mudam.
     *
     * @throws IllegalArgumentException nome de ferramenta que não existe, ou ligar sem ter gerado a chave
     */
    @Transactional
    public McpAccess update(Long systemId, Boolean enabled, DataLevel level, List<String> tools) {
        McpAccess access = accessFor(systemId);
        if (tools != null) {
            Set<String> names = new LinkedHashSet<>();
            for (String name : tools) {
                McpTool tool = McpTool.byWire(name).orElseThrow(() -> new IllegalArgumentException("Ferramenta desconhecida: " + name));
                names.add(tool.wire());
            }
            access.setTools(String.join(",", names));
        }
        if (level != null) {
            access.setDataLevel(level);
        }
        if (enabled != null) {
            if (enabled && access.getKeyHash() == null) {
                throw new IllegalArgumentException("Gere uma chave antes de ligar o acesso.");
            }
            access.setEnabled(enabled);
        }
        return access;
    }

    @Transactional
    public void log(Long systemId, String tool, boolean ok, long durationMs, String detail) {
        McpCallLog entry = new McpCallLog();
        entry.setSystemId(systemId);
        entry.setTool(tool);
        entry.setCalledAt(LocalDateTime.now());
        entry.setOk(ok);
        entry.setDurationMs(durationMs);
        entry.setDetail(detail == null ? null : detail.substring(0, Math.min(detail.length(), LOG_DETAIL_MAX_CHARS)));
        logRepository.persist(entry);
    }

    /** Nome com que a conexão (o "initialize" do protocolo) aparece no registro de chamadas. */
    static final String HANDSHAKE_TOOL = "conexão";
    static final long HANDSHAKE_LOG_EVERY_MINUTES = 5;

    /**
     * A conexão deve ser anotada? Sim, a não ser que a última linha do registro já seja uma conexão recente:
     * o Claude Code conecta a cada sessão e a cada conferência, e isso não pode encher o registro.
     */
    static boolean shouldLogHandshake(McpCallLog last, LocalDateTime now) {
        if (last == null || !HANDSHAKE_TOOL.equals(last.getTool()) || last.getCalledAt() == null) {
            return true;
        }
        return last.getCalledAt().isBefore(now.minusMinutes(HANDSHAKE_LOG_EVERY_MINUTES));
    }

    /** Anota que o Claude Code conectou, para a tela saber que a ligação funciona antes da primeira consulta. */
    public void noteHandshake(Long systemId) {
        List<McpCallLog> last = recentCalls(systemId, 1);
        if (shouldLogHandshake(last.isEmpty() ? null : last.get(0), LocalDateTime.now())) {
            log(systemId, HANDSHAKE_TOOL, true, 0, null);
        }
    }

    public List<McpCallLog> recentCalls(Long systemId, int limit) {
        return logRepository.recent(systemId, Math.max(1, Math.min(limit, MAX_RECENT_LOGS)));
    }

    /** Apaga o que este módulo guarda sobre o sistema removido (evento disparado pelo SystemCleanup). */
    @Transactional
    void onSystemRemoval(@Observes SystemRemoval event) {
        purge(event.systemId());
    }

    /** Remove acesso e registro de um sistema que está sendo apagado. */
    @Transactional
    public void purge(Long systemId) {
        logRepository.deleteBySystemId(systemId);
        McpAccess access = accessRepository.findBySystemId(systemId);
        if (access != null) {
            accessRepository.delete(access);
        }
    }

    private McpAccess accessFor(Long systemId) {
        McpAccess access = accessRepository.findBySystemId(systemId);
        if (access == null) {
            access = new McpAccess();
            access.setSystemId(systemId);
            accessRepository.persist(access);
        }
        return access;
    }
}
