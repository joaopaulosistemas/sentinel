package app.controller;

import app.seguranca.AuthenticatedUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// Anotação própria que só injeta o usuário: não restringe quem chama o endpoint.
@RestController
public class UsuarioController {
    @GetMapping("/eu")
    public String eu(@AuthenticatedUser Object usuario) { return "ok"; }
}
