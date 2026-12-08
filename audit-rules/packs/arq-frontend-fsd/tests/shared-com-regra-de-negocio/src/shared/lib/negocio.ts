// ruleid: sentinel-arch-conv-shared-sem-regra-de-negocio
export class Pedido {
  total = 0;
}

// ruleid: sentinel-arch-conv-shared-sem-regra-de-negocio
export const Order = { status: 'novo' };

// ruleid: sentinel-arch-conv-shared-sem-regra-de-negocio
export class PedidoService {
  fechar(): void {}
}

// ruleid: sentinel-arch-conv-shared-sem-regra-de-negocio
export function calcularFatura(): number { return 0; }

// ruleid: sentinel-arch-conv-shared-sem-regra-de-negocio
export const pagamentoPadrao = 'pix';
