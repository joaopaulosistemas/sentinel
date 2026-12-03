package com.sentinel.audit.service;

import com.sentinel.audit.events.SystemRemoval;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;

/**
 * Avisa os outros módulos de que um sistema está sendo removido, para que apaguem o que guardam sobre ele.
 * Os observadores de {@link SystemRemoval} são síncronos e rodam na transação de quem chama.
 */
@ApplicationScoped
public class SystemCleanup {

    @Inject
    Event<SystemRemoval> removal;

    public void purgeRelated(Long systemId) {
        removal.fire(new SystemRemoval(systemId));
    }
}
