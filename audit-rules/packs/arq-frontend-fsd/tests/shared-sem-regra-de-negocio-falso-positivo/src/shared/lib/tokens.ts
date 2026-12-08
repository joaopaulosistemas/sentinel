// UI base e tokens: "order" dentro de outra palavra não é o domínio Pedido.
// ok: sentinel-arch-conv-shared-sem-regra-de-negocio
export const borderRadius = 4;

// ok: sentinel-arch-conv-shared-sem-regra-de-negocio
export function sortOrder(a: number, b: number): number { return a - b; }

// ok: sentinel-arch-conv-shared-sem-regra-de-negocio
export function reorderItems<T>(xs: T[]): T[] { return [...xs].reverse(); }

// ok: sentinel-arch-conv-shared-sem-regra-de-negocio
export const zIndexOrder = 10;
