package app.resource;

import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.Path;

@Path("/publico")
@PermitAll
public class PublicoResource {
}
