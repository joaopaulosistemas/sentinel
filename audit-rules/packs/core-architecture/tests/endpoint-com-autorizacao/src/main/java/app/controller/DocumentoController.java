package app.controller;

import org.springframework.security.access.prepost.PostAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DocumentoController {
    @GetMapping("/documentos/{id}")
    @PostAuthorize("returnObject.dono == authentication.name")
    public Object ler(Long id) { return null; }
}
