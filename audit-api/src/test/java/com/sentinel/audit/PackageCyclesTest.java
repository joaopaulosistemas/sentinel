package com.sentinel.audit;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Os pacotes de {@code com.sentinel.audit} não podem depender uns dos outros em ciclo (a auditoria #82 achou um ciclo
 * entre actions, dto, iso, mcp e service). Lê os imports do código-fonte, monta o grafo entre pacotes e procura
 * componentes fortemente conexos (Tarjan); qualquer componente com mais de um pacote é ciclo.
 */
class PackageCyclesTest {

    private static final Path RAIZ = Path.of("src/main/java/com/sentinel/audit");
    private static final Pattern IMPORT = Pattern.compile(
            "^import\\s+(?:static\\s+)?com\\.sentinel\\.audit\\.([\\w.]+);", Pattern.MULTILINE);

    @Test
    void pacotesNaoFormamCiclo() throws IOException {
        Map<String, Set<String>> grafo = grafoDePacotes();
        assertTrue(grafo.size() > 5, "o teste deveria enxergar os pacotes do audit-api (rodou fora do módulo?)");

        List<Set<String>> ciclos = new ArrayList<>();
        for (Set<String> componente : new Tarjan(grafo).componentes()) {
            if (componente.size() > 1) {
                ciclos.add(componente);
            }
        }
        assertEquals(List.of(), ciclos, "pacotes em ciclo de dependência");
    }

    @Test
    void detectaUmCicloQuandoEleExiste() {
        Map<String, Set<String>> grafo = new TreeMap<>();
        grafo.put("a", Set.of("b"));
        grafo.put("b", Set.of("c"));
        grafo.put("c", Set.of("a"));
        grafo.put("d", Set.of("a"));

        List<Set<String>> componentes = new Tarjan(grafo).componentes();

        assertTrue(componentes.contains(new TreeSet<>(Set.of("a", "b", "c"))), componentes.toString());
        assertTrue(componentes.contains(new TreeSet<>(Set.of("d"))), componentes.toString());
    }

    private static Map<String, Set<String>> grafoDePacotes() throws IOException {
        Map<String, Set<String>> grafo = new TreeMap<>();
        try (Stream<Path> arquivos = Files.walk(RAIZ)) {
            for (Path arquivo : arquivos.filter(p -> p.toString().endsWith(".java")).toList()) {
                String pacote = pacoteDe(RAIZ.relativize(arquivo.getParent()).toString());
                Set<String> destinos = grafo.computeIfAbsent(pacote, k -> new TreeSet<>());
                Matcher m = IMPORT.matcher(Files.readString(arquivo, StandardCharsets.UTF_8));
                while (m.find()) {
                    String destino = semClasse(m.group(1));
                    if (!destino.equals(pacote)) {
                        destinos.add(destino);
                    }
                }
            }
        }
        return grafo;
    }

    private static String pacoteDe(String caminhoRelativo) {
        return caminhoRelativo.isEmpty() ? "(raiz)" : caminhoRelativo.replace('/', '.').replace('\\', '.');
    }

    /** {@code service.Foo} ou {@code service.Foo.BAR} (import static) viram {@code service}. */
    private static String semClasse(String importado) {
        String[] partes = importado.split("\\.");
        int fim = partes.length;
        while (fim > 0 && Character.isUpperCase(partes[fim - 1].charAt(0))) {
            fim--;
        }
        return fim == 0 ? "(raiz)" : String.join(".", List.of(partes).subList(0, fim));
    }

    /** Componentes fortemente conexos (algoritmo de Tarjan). */
    private static final class Tarjan {
        private final Map<String, Set<String>> grafo;
        private final Map<String, Integer> indice = new HashMap<>();
        private final Map<String, Integer> menor = new HashMap<>();
        private final Deque<String> pilha = new ArrayDeque<>();
        private final Set<String> naPilha = new TreeSet<>();
        private final List<Set<String>> componentes = new ArrayList<>();
        private int proximo;

        Tarjan(Map<String, Set<String>> grafo) {
            this.grafo = grafo;
        }

        List<Set<String>> componentes() {
            for (String v : grafo.keySet()) {
                if (!indice.containsKey(v)) {
                    visitar(v);
                }
            }
            return componentes;
        }

        private void visitar(String v) {
            indice.put(v, proximo);
            menor.put(v, proximo);
            proximo++;
            pilha.push(v);
            naPilha.add(v);
            for (String w : grafo.getOrDefault(v, Set.of())) {
                if (!indice.containsKey(w)) {
                    visitar(w);
                    menor.put(v, Math.min(menor.get(v), menor.get(w)));
                } else if (naPilha.contains(w)) {
                    menor.put(v, Math.min(menor.get(v), indice.get(w)));
                }
            }
            if (menor.get(v).equals(indice.get(v))) {
                Set<String> componente = new TreeSet<>();
                String w;
                do {
                    w = pilha.pop();
                    naPilha.remove(w);
                    componente.add(w);
                } while (!w.equals(v));
                componentes.add(componente);
            }
        }
    }
}
