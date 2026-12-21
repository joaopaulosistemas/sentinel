// Casos de teste de sentinel-js-bugs.yml
declare const el: unknown;
declare const outro: unknown;

function typeofSemAspas() {
  // ruleid: sentinel-js-typeof-invalido
  if (typeof el !== undefined && el !== null) { return 1; }
  // ruleid: sentinel-js-typeof-invalido
  if (typeof el === undefined) { return 2; }
  // ruleid: sentinel-js-typeof-invalido
  if (typeof el == null) { return 3; }
  // ruleid: sentinel-js-typeof-invalido
  if (typeof el === "strnig") { return 4; }
  // ruleid: sentinel-js-typeof-invalido
  if (typeof el !== 'Object') { return 5; }

  // ok: sentinel-js-typeof-invalido
  if (typeof el !== 'undefined' && el !== null) { return 6; }
  // ok: sentinel-js-typeof-invalido
  if (typeof el === "function") { return 7; }
  // ok: sentinel-js-typeof-invalido
  if (typeof el === typeof outro) { return 8; }
  // ok: sentinel-js-typeof-invalido
  if (el !== undefined) { return 9; }
  return 0;
}
