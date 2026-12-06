export function lembrar(movie: any, atraso: number, fn: () => void): void {
  // ruleid: sentinel-js-timer-string
  setTimeout("alert('Lembrete: " + movie.title + "');", atraso * 1000);
  // ruleid: sentinel-js-timer-string
  setInterval(`atualiza('${movie.id}')`, 1000);
  // ruleid: sentinel-js-timer-string
  window.setTimeout("alert('" + movie.title + "')", 10);
  // ok: sentinel-js-timer-string
  setTimeout(fn, atraso);
  // ok: sentinel-js-timer-string
  setTimeout(() => alert(movie.title), atraso);
  // ok: sentinel-js-timer-string
  setTimeout("alert('fixo')", atraso);
}
