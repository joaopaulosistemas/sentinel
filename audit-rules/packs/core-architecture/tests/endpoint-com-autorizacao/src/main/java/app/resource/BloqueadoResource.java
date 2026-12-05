package app.resource;

import jakarta.annotation.security.DenyAll;
import jakarta.ws.rs.Path;

@Path("/legado")
@DenyAll
public class BloqueadoResource {
}
