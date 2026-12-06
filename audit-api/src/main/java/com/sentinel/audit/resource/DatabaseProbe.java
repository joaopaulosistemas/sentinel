package com.sentinel.audit.resource;

/**
 * Verificação de que o banco responde. Existe como interface para o readiness poder ser testado
 * sem Quarkus nem Postgres. Lança qualquer exceção quando o banco não responde.
 */
@FunctionalInterface
public interface DatabaseProbe {

    void ping() throws Exception;
}
