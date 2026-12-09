// ok: sentinel-arch-conv-ui-sem-acesso-a-dados
// Esta lista usa HttpClient para buscar os itens (comentário não é violação).
// ruleid: sentinel-arch-conv-ui-sem-acesso-a-dados
import { HttpClient } from '@angular/common/http';

export class Lista {
  // ok: sentinel-arch-conv-ui-sem-acesso-a-dados
  constructor(private readonly http: HttpClient) {}
}
