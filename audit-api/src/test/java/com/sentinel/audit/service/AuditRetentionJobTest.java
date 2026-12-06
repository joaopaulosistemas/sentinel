package com.sentinel.audit.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sentinel.audit.model.AuditRun;
import com.sentinel.audit.model.AuditStatus;
import com.sentinel.audit.model.AuditedSystem;
import com.sentinel.audit.repository.AuditRunRepository;
import com.sentinel.audit.repository.AuditedSystemRepository;
import jakarta.enterprise.inject.Vetoed;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A purga apaga dados de verdade: aqui ela roda em memória, com repositórios falsos, e o teste confere
 * exatamente quais auditorias foram apagadas. Os campos e o método são do pacote, então não precisa de CDI.
 */
class AuditRetentionJobTest {

    private FakeSystems systems;
    private FakeRuns runs;
    private AuditRetentionJob job;
    private long nextRunId;

    @BeforeEach
    void setUp() {
        systems = new FakeSystems();
        runs = new FakeRuns();
        job = new AuditRetentionJob();
        job.systemRepository = systems;
        job.auditRunRepository = runs;
        job.days = 90;
        job.keep = 2;
        nextRunId = 1;
    }

    @Vetoed // fora do CDI: herda de um bean e, sem isto, o Quarkus acusa dependência ambígua
    static final class FakeSystems extends AuditedSystemRepository {
        final List<AuditedSystem> rows = new ArrayList<>();
        int listAllCalls;

        @Override
        public List<AuditedSystem> listAll() {
            listAllCalls++;
            return new ArrayList<>(rows);
        }
    }

    @Vetoed // fora do CDI: herda de um bean e, sem isto, o Quarkus acusa dependência ambígua
    static final class FakeRuns extends AuditRunRepository {
        final List<AuditRun> rows = new ArrayList<>();
        final List<AuditRun> deleted = new ArrayList<>();
        int findCalls;

        @Override
        public List<AuditRun> findBySystemIds(Collection<Long> systemIds) {
            findCalls++;
            Set<Long> wanted = new HashSet<>(systemIds);
            List<AuditRun> out = new ArrayList<>();
            // Ordem crescente de propósito (o banco devolve da mais nova para a mais antiga): o job não pode depender dela.
            for (AuditRun r : rows) {
                if (wanted.contains(r.getSystem().getId())) {
                    out.add(r);
                }
            }
            return out;
        }

        @Override
        public void delete(AuditRun run) {
            deleted.add(run);
        }
    }

    private AuditedSystem system(long id) {
        AuditedSystem s = new AuditedSystem();
        s.setId(id);
        s.setName("sistema-" + id);
        systems.rows.add(s);
        return s;
    }

    private AuditRun run(AuditedSystem system, int daysAgo, AuditStatus status) {
        AuditRun r = new AuditRun();
        r.setId(nextRunId++);
        r.setSystem(system);
        r.setStatus(status);
        r.setStartedAt(LocalDateTime.now().minusDays(daysAgo));
        runs.rows.add(r);
        return r;
    }

    private Set<Long> deletedIds() {
        Set<Long> ids = new HashSet<>();
        runs.deleted.forEach(r -> ids.add(r.getId()));
        assertEquals(runs.deleted.size(), ids.size(), "nenhuma auditoria é apagada duas vezes");
        return ids;
    }

    @Test
    void semDiasConfiguradosNaoApagaNadaNemConsultaOBanco() {
        AuditedSystem a = system(1);
        run(a, 500, AuditStatus.COMPLETED);
        run(a, 400, AuditStatus.COMPLETED);
        run(a, 300, AuditStatus.COMPLETED);

        job.days = 0;
        job.purge();
        job.days = -5;
        job.purge();

        assertTrue(runs.deleted.isEmpty(), "retenção desligada: nada some");
        assertEquals(0, systems.listAllCalls);
        assertEquals(0, runs.findCalls);
    }

    @Test
    void asKeepMaisRecentesDeCadaSistemaFicamMesmoVencidas() {
        AuditedSystem a = system(1);
        AuditRun velha1 = run(a, 400, AuditStatus.COMPLETED);
        AuditRun velha2 = run(a, 300, AuditStatus.COMPLETED);
        AuditRun velha3 = run(a, 200, AuditStatus.COMPLETED);
        AuditRun velha4 = run(a, 150, AuditStatus.COMPLETED);

        job.keep = 2;
        job.purge();

        assertEquals(Set.of(velha1.getId(), velha2.getId()), deletedIds());
        assertTrue(!runs.deleted.contains(velha3) && !runs.deleted.contains(velha4), "as 2 mais novas ficam, mesmo passando de 90 dias");
    }

    @Test
    void soAsVencidasSaoApagadas() {
        AuditedSystem a = system(1);
        job.keep = 1;
        AuditRun vencida1 = run(a, 200, AuditStatus.COMPLETED);
        AuditRun vencida2 = run(a, 120, AuditStatus.FAILED);
        run(a, 60, AuditStatus.COMPLETED);   // dentro do prazo, fora do keep: fica
        run(a, 30, AuditStatus.CANCELLED);   // dentro do prazo: fica
        run(a, 1, AuditStatus.COMPLETED);    // a mais recente: fica

        job.purge();

        assertEquals(Set.of(vencida1.getId(), vencida2.getId()), deletedIds());
    }

    @Test
    void auditoriaEmAndamentoNuncaEApagadaMesmoVelha() {
        AuditedSystem a = system(1);
        job.keep = 1;
        run(a, 500, AuditStatus.PENDING);
        run(a, 450, AuditStatus.RUNNING);
        AuditRun vencida = run(a, 400, AuditStatus.COMPLETED);
        run(a, 1, AuditStatus.COMPLETED);

        job.purge();

        assertEquals(Set.of(vencida.getId()), deletedIds());
    }

    @Test
    void sistemasDiferentesSaoTratadosSeparadamente() {
        AuditedSystem a = system(1);
        AuditedSystem b = system(2);
        job.keep = 2;
        // A: três vencidas; B: uma vencida. Misturadas, as 2 mais novas do conjunto seriam (A 200, B 150) e o job
        // apagaria também a mais nova de A; separadas, A perde só a mais antiga e B não perde nada.
        AuditRun a400 = run(a, 400, AuditStatus.COMPLETED);
        run(a, 300, AuditStatus.COMPLETED);
        run(a, 200, AuditStatus.COMPLETED);
        run(b, 150, AuditStatus.COMPLETED);

        job.purge();

        assertEquals(Set.of(a400.getId()), deletedIds());
    }

    @Test
    void cadaSistemaPreservaAsSuasProprias() {
        AuditedSystem a = system(1);
        AuditedSystem b = system(2);
        job.keep = 1;
        // Intercaladas de propósito: a ordem da lista não pode importar.
        AuditRun a300 = run(a, 300, AuditStatus.COMPLETED);
        AuditRun b500 = run(b, 500, AuditStatus.COMPLETED);
        run(a, 250, AuditStatus.COMPLETED);   // a mais nova de A: fica
        run(b, 100, AuditStatus.COMPLETED);   // a mais nova de B: fica
        AuditRun b400 = run(b, 400, AuditStatus.COMPLETED);

        job.purge();

        assertEquals(Set.of(a300.getId(), b500.getId(), b400.getId()), deletedIds());
        assertEquals(1, runs.findCalls, "uma consulta para todos os sistemas, não uma por sistema");
    }

    @Test
    void keepZeroOuNegativoAindaPreservaAMaisRecente() {
        AuditedSystem a = system(1);
        AuditRun velha = run(a, 300, AuditStatus.COMPLETED);
        AuditRun maisNova = run(a, 200, AuditStatus.COMPLETED);

        job.keep = 0;
        job.purge();
        assertEquals(Set.of(velha.getId()), deletedIds());
        assertTrue(!runs.deleted.contains(maisNova));

        runs.deleted.clear();
        job.keep = -3;
        job.purge();
        assertEquals(Set.of(velha.getId()), deletedIds());
    }

    @Test
    void semSistemasOuSemAuditoriasNaoApagaNada() {
        job.purge();
        assertTrue(runs.deleted.isEmpty());

        system(1);
        job.purge();
        assertTrue(runs.deleted.isEmpty());
    }

    @Test
    void auditoriaDeSistemaForaDaListaNaoEApagada() {
        AuditedSystem a = system(1);
        AuditedSystem fora = new AuditedSystem();
        fora.setId(99L);
        job.keep = 1;
        run(a, 1, AuditStatus.COMPLETED);
        run(fora, 500, AuditStatus.COMPLETED);
        run(fora, 400, AuditStatus.COMPLETED);

        job.purge();

        assertTrue(runs.deleted.isEmpty(), "só entram os sistemas devolvidos por listAll");
    }
}
