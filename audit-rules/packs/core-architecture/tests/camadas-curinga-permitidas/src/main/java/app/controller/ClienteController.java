package app.controller;

// ok: sentinel-arch-layer-resource-repository
import app.repositoryutil.*;
import org.springframework.data.domain.*;
import org.springframework.security.access.prepost.PreAuthorize;

@PreAuthorize("isAuthenticated()")
public class ClienteController {
}
