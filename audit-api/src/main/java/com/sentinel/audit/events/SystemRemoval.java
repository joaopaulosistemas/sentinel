package com.sentinel.audit.events;

/**
 * Evento CDI disparado quando um sistema está sendo apagado, antes de a linha dele sair do banco.
 * <p>
 * Cada módulo que guarda dados por sistema (MCP, pedidos pendentes, revisão do Claude, ajustes do motor) observa
 * este evento e apaga o que é dele. Assim o {@code service} não precisa conhecer esses módulos, e os pacotes não
 * formam ciclo de dependência (o evento fica num pacote próprio, que não depende de nenhum outro). Os observadores são síncronos e rodam na transação de quem dispara.
 *
 * @param systemId identificador do sistema que está sendo apagado
 */
public record SystemRemoval(Long systemId) {
}
