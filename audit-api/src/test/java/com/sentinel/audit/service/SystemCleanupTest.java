package com.sentinel.audit.service;

import com.sentinel.audit.events.SystemRemoval;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.NotificationOptions;
import jakarta.enterprise.util.TypeLiteral;
import org.junit.jupiter.api.Test;

import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionStage;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SystemCleanupTest {

    /** Guarda os eventos disparados, no lugar do barramento do CDI. */
    private static final class EventosGravados implements Event<SystemRemoval> {
        final List<SystemRemoval> disparados = new ArrayList<>();

        @Override
        public void fire(SystemRemoval event) {
            disparados.add(event);
        }

        @Override
        public <U extends SystemRemoval> CompletionStage<U> fireAsync(U event) {
            throw new UnsupportedOperationException("a limpeza é síncrona, na transação de quem chama");
        }

        @Override
        public <U extends SystemRemoval> CompletionStage<U> fireAsync(U event, NotificationOptions options) {
            throw new UnsupportedOperationException("a limpeza é síncrona, na transação de quem chama");
        }

        @Override
        public Event<SystemRemoval> select(Annotation... qualifiers) {
            return this;
        }

        @Override
        public <U extends SystemRemoval> Event<U> select(Class<U> subtype, Annotation... qualifiers) {
            throw new UnsupportedOperationException();
        }

        @Override
        public <U extends SystemRemoval> Event<U> select(TypeLiteral<U> subtype, Annotation... qualifiers) {
            throw new UnsupportedOperationException();
        }
    }

    @Test
    void avisaOsModulosComOIdDoSistemaRemovidoUmaVezSo() {
        SystemCleanup cleanup = new SystemCleanup();
        EventosGravados eventos = new EventosGravados();
        cleanup.removal = eventos;

        cleanup.purgeRelated(42L);

        assertEquals(List.of(new SystemRemoval(42L)), eventos.disparados);
    }
}
