package app.controller;

// ruleid: sentinel-arch-layer-resource-repository
import app.repository.cliente.*;
import org.springframework.security.access.prepost.PreAuthorize;

@PreAuthorize("isAuthenticated()")
public class ClienteController {
}
