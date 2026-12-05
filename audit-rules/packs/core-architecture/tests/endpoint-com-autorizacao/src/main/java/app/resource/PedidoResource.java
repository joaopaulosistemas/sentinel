package app.resource;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Path;

@Path("/pedidos") @RolesAllowed("auditor") public class PedidoResource {
}
