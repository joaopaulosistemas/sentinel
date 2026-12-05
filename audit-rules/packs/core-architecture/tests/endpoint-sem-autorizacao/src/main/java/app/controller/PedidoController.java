package app.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PedidoController {
    @GetMapping("/pedidos")
    public String listar() { return "[]"; }
}
