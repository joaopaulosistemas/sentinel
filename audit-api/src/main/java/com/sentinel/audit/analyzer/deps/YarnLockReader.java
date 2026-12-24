package com.sentinel.audit.analyzer.deps;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lê o {@code yarn.lock} (formato v1 e o YAML do Yarn 2+): cada bloco tem um cabeçalho com as faixas pedidas
 * ({@code lodash@^4.0.0, lodash@^4.1.0:}) e, abaixo, a versão instalada. Pacotes locais (arquivo, link,
 * workspace) não vêm do registro npm e ficam de fora.
 */
final class YarnLockReader {

    private static final Pattern VERSION_LINE = Pattern.compile("^ {2}version:? +\"?([^\"\\s]+)\"?\\s*$");
    private static final List<String> LOCAL_PROTOCOLS = List.of("file:", "link:", "portal:", "workspace:");
    private static final String ALIAS_PROTOCOL = "npm:";

    private YarnLockReader() {}

    static List<Dependency> read(Path file, String rel) throws IOException {
        List<Dependency> out = new ArrayList<>();
        String name = null;
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (!line.isBlank() && !Character.isWhitespace(line.charAt(0))) {
                name = packageName(line);
                continue;
            }
            Matcher version = VERSION_LINE.matcher(line);
            if (name != null && version.matches()) {
                out.add(new Dependency("npm", name, version.group(1), rel));
                name = null;
            }
        }
        return out;
    }

    /** Nome no registro npm do cabeçalho de um bloco, ou {@code null} se a linha não é de um pacote dele. */
    private static String packageName(String header) {
        if (!header.endsWith(":")) {
            return null;
        }
        String spec = header.substring(0, header.length() - 1).replace("\"", "").split(",", 2)[0].strip();
        int at = spec.indexOf('@', 1);
        if (at < 0) {
            return null;
        }
        String range = spec.substring(at + 1);
        if (LOCAL_PROTOCOLS.stream().anyMatch(range::startsWith)) {
            return null;
        }
        // Apelido ("meu-chalk@npm:chalk@^4"): o que está instalado é o pacote depois do "npm:".
        if (range.startsWith(ALIAS_PROTOCOL)) {
            String target = range.substring(ALIAS_PROTOCOL.length());
            int targetAt = target.indexOf('@', 1);
            if (targetAt > 0) {
                return target.substring(0, targetAt);
            }
        }
        return spec.substring(0, at);
    }
}
