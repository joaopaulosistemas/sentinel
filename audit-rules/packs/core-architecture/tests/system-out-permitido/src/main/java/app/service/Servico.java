package app.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Antes era assim (não faça):
 * ok: sentinel-arch-conv-sem-system-out
 *     System.out.println("processando " + id);
 */
class Servico {
    private static final Logger LOG = LoggerFactory.getLogger(Servico.class);

    void processar(long id) {
        LOG.info("processando {}", id);
        // ok: sentinel-arch-conv-sem-system-out
        // System.out.println("debug " + id);
        // ok: sentinel-arch-conv-sem-system-out
        System.out.flush();
    }
}
