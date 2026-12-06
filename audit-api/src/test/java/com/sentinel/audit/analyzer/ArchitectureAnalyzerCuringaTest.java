package com.sentinel.audit.analyzer;

import com.sentinel.audit.model.AuditRun;
import com.sentinel.audit.model.AuditedSystem;
import com.sentinel.audit.model.Stack;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Import curinga na regra "controller acessando repositório" do {@link ArchitectureAnalyzer}: {@code import x.repository.*;}
 * traz o pacote inteiro e é o mesmo acesso direto que {@code import x.UserRepository;}.
 */
class ArchitectureAnalyzerCuringaTest {

    private long achadosDeBypass(String imports) throws IOException {
        Path tempDir = Files.createTempDirectory("curinga");
        Files.writeString(tempDir.resolve("UserController.java"),
                "package com.example.web;\n" + imports + "\n@RestController\npublic class UserController {\n}\n");
        AuditedSystem system = new AuditedSystem();
        system.setStack(Stack.JAVA);
        AuditRun run = new AuditRun();
        run.setSystem(system);
        return new ArchitectureAnalyzer().analyze(tempDir, run).findings().stream()
                .filter(f -> f.getRuleId().equals("arch-controller-bypass-service")).count();
    }

    @Test
    void importCuringaDoPacoteRepositoryNoControllerEhApontado() throws IOException {
        assertEquals(1, achadosDeBypass("import com.example.repository.*;"));
        assertEquals(1, achadosDeBypass("import com.example.repositories.*;"));
        assertEquals(1, achadosDeBypass("import com.example.UserRepository.*;"));
        assertEquals(1, achadosDeBypass("import   com.example.repository.* ;"));
    }

    @Test
    void importNominalContinuaApontado() throws IOException {
        assertEquals(1, achadosDeBypass("import com.example.UserRepository;"));
    }

    @Test
    void importCuringaDeOutroPacoteOuComentadoOuDeBibliotecaNaoEApontado() throws IOException {
        assertEquals(0, achadosDeBypass("import com.example.service.*;\nimport java.util.*;"));
        assertEquals(0, achadosDeBypass("import com.example.repositoryutil.*;"));
        assertEquals(0, achadosDeBypass("// import com.example.repository.*;"));
        assertEquals(0, achadosDeBypass(" * import com.example.repository.*;"));
        assertEquals(0, achadosDeBypass("import org.springframework.data.repository.*;"));
        assertEquals(0, achadosDeBypass("import jakarta.persistence.*;"));
    }

    @Test
    void importCuringaDeRepositoryForaDeControllerNaoEApontado() throws IOException {
        Path tempDir = Files.createTempDirectory("curinga");
        Files.writeString(tempDir.resolve("UserService.java"),
                "package com.example.service;\nimport com.example.repository.*;\n@ApplicationScoped\npublic class UserService {\n}\n");
        AuditedSystem system = new AuditedSystem();
        system.setStack(Stack.JAVA);
        AuditRun run = new AuditRun();
        run.setSystem(system);
        assertEquals(0, new ArchitectureAnalyzer().analyze(tempDir, run).findings().stream()
                .filter(f -> f.getRuleId().equals("arch-controller-bypass-service")).count());
    }
}
