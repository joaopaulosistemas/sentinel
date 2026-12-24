package com.sentinel.audit.analyzer.deps;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lê o {@code pnpm-lock.yaml} (lockfileVersion 6 e 9): as chaves de {@code packages} são
 * {@code nome@versão}, na v6 com {@code /} na frente e os pares entre parênteses. Chaves sem versão numérica
 * (diretório, tarball, git) ficam de fora.
 */
final class PnpmLockReader {

    private static final Pattern PACKAGE_KEY =
            Pattern.compile("^/?((?:@[^/@]+/)?[^/@(]+)@(\\d[\\w.+\\-]*)(?:\\(.*)?$");

    private PnpmLockReader() {}

    static List<Dependency> read(Path file, String rel) throws IOException {
        LoaderOptions options = new LoaderOptions();
        options.setCodePointLimit(Math.toIntExact(Files.size(file)) + 1); // quem chama já limitou o tamanho
        Yaml yaml = new Yaml(new SafeConstructor(options));
        List<Dependency> out = new ArrayList<>();
        // O pnpm pode gravar mais de um documento no mesmo arquivo.
        for (Object document : yaml.loadAll(Files.readString(file, StandardCharsets.UTF_8))) {
            if (document instanceof Map<?, ?> root && root.get("packages") instanceof Map<?, ?> packages) {
                for (Object key : packages.keySet()) {
                    Matcher m = PACKAGE_KEY.matcher(String.valueOf(key));
                    if (m.matches()) {
                        out.add(new Dependency("npm", m.group(1), m.group(2), rel));
                    }
                }
            }
        }
        return out;
    }
}
