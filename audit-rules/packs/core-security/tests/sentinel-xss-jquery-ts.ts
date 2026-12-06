import * as $ from 'jquery';

export function mostraContato(event: any, u: any, texto: string): void {
  // ruleid: sentinel-xss-jquery-html
  $('#' + event.target.id).replaceWith(u.emailAddress);
  // ruleid: sentinel-xss-jquery-html
  $('#painel').html(texto);
  // ok: sentinel-xss-jquery-html
  $('#painel').text(texto);
  // ok: sentinel-xss-jquery-html
  $('#painel').html('<b>fixo</b>');
}
