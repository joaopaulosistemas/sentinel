package app.resource;

import io.quarkus.security.Authenticated;
import jakarta.ws.rs.Path;

@Path("/conta")
@Authenticated
public class ContaResource {
}
