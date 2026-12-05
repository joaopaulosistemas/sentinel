package app.resource;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

@Path("/pedidos")
public class PedidoResource {
    @GET
    public String listar() { return "[]"; }
}
