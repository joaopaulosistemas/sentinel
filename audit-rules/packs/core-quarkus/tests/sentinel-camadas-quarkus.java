package demo;

import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

// ruleid: sentinel-camadas-quarkus-resource-usa-repository
@Path("/contas")
class ContaResource {
    @Inject
    ContaRepository repo;
}

// ruleid: sentinel-camadas-quarkus-resource-usa-repository
@Path("/clientes")
class ClienteResource {
    private final ClienteDao dao;

    ClienteResource(ClienteDao dao) {
        this.dao = dao;
    }
}

// ruleid: sentinel-camadas-quarkus-resource-usa-repository
@Path("/saldos")
class SaldoResource {
    @Inject
    EntityManager em;
}

// ok: sentinel-camadas-quarkus-resource-usa-repository
@Path("/extratos")
class ExtratoResource {
    @Inject
    ExtratoService service;
}

// ok: sentinel-camadas-quarkus-resource-usa-repository
class ContaService {
    @Inject
    ContaRepository repo;
}
