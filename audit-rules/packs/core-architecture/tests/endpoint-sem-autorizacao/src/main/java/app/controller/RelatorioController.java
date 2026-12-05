package app.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RelatorioController {
    // @PreAuthorize("hasRole('ADMIN')")   desligado "só para testar" e esquecido
    @GetMapping("/relatorios")
    public String listar() { return "[]"; }
}
