package app.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PedidoController {
    @GetMapping("/pedidos")
    @PreAuthorize("hasRole('AUDITOR')")
    public String listar() { return "[]"; }
}
