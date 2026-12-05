package app.controller;

// ruleid: sentinel-arch-layer-resource-repository
import app.repository.ClienteRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;

@RestController
@PreAuthorize("hasRole('ADMIN')")
public class ClienteController {
}
