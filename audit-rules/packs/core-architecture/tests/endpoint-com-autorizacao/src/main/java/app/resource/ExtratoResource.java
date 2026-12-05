package app.resource;

import io.quarkus.security.PermissionsAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

@Path("/extrato")
public class ExtratoResource {
    @GET
    @PermissionsAllowed("extrato:ler")
    public String ler() { return "[]"; }
}
