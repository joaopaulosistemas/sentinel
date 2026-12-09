// ok: sentinel-arch-conv-ui-sem-acesso-a-dados
// Os dados chegam por @Input; quem usa HttpClient e @ngrx/store é a feature.
// ok: sentinel-arch-conv-ui-sem-acesso-a-dados
import { Component, EventEmitter, Input, Output } from '@angular/core';
// ok: sentinel-arch-conv-ui-sem-acesso-a-dados
// import { HttpClient } from '@angular/common/http';

export class Lista {
  @Input() itens: string[] = [];
  @Output() escolhido = new EventEmitter<string>();
}
