package app.service;

class Relatorio {
    void imprimir(String s) {
        // ruleid: sentinel-arch-conv-sem-system-out
        System.out.println(s);
        // ruleid: sentinel-arch-conv-sem-system-out
        System.err.printf("%s%n", s);
        // ruleid: sentinel-arch-conv-sem-system-out
        if (s.isEmpty()) { log(); System.out.print("vazio"); }
    }

    void log() {
    }
}
