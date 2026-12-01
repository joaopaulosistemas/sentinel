const $ = require('jquery');

function mostra(texto) {
  // ruleid: sentinel-xss-jquery-html
  $('#painel').html(texto);
  // ok: sentinel-xss-jquery-html
  $('#painel').text(texto);
}
