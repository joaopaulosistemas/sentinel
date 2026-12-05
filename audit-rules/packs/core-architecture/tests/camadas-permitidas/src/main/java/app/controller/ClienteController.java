package app.controller;

import app.service.ClienteService;
// ok: sentinel-arch-layer-resource-repository
import app.service.ClienteRepositoryAdapter;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;

@PreAuthorize("isAuthenticated()")
public class ClienteController {
}
