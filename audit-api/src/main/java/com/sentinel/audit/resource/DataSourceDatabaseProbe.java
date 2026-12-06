package com.sentinel.audit.resource;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * Sonda de produção: pega uma conexão do pool e confere com {@link Connection#isValid(int)}.
 */
@ApplicationScoped
public class DataSourceDatabaseProbe implements DatabaseProbe {

    /** Segundos que o driver espera pela resposta; menor que o timeout da probe do Kubernetes (5 s). */
    static final int TIMEOUT_SEGUNDOS = 2;

    private final DataSource dataSource;

    @Inject
    public DataSourceDatabaseProbe(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void ping() throws SQLException {
        try (Connection c = dataSource.getConnection()) {
            if (!c.isValid(TIMEOUT_SEGUNDOS)) {
                throw new SQLException("conexão inválida");
            }
        }
    }
}
