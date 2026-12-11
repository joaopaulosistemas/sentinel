import type { KeyboardEvent, ReactNode } from 'react';

/** Destino da tecla no padrão ARIA de tabs (ativação automática, com volta nas pontas); null quando a tecla não navega. */
export function proximaAbaDe<T extends string>(ids: readonly T[], atual: T, tecla: string): T | null {
  const posicao = ids.indexOf(atual);
  if (tecla === 'ArrowRight') return ids[(posicao + 1) % ids.length];
  if (tecla === 'ArrowLeft') return ids[(posicao - 1 + ids.length) % ids.length];
  if (tecla === 'Home') return ids[0];
  if (tecla === 'End') return ids[ids.length - 1];
  return null;
}

interface IAbaBotaoProps {
  tabId: string;
  panelId: string;
  ativa: boolean;
  padding?: string;
  onSelect: () => void;
  onKeyDown: (evento: KeyboardEvent<HTMLButtonElement>) => void;
  children: ReactNode;
}

/** Botão de uma aba (role="tab") com o visual de sublinhado das telas de Claude e de Achados. */
export function AbaBotao({ tabId, panelId, ativa, padding = '10px 16px', onSelect, onKeyDown, children }: IAbaBotaoProps) {
  return (
    <button
      type="button"
      role="tab"
      id={tabId}
      aria-selected={ativa}
      aria-controls={panelId}
      tabIndex={ativa ? 0 : -1}
      onKeyDown={onKeyDown}
      onClick={onSelect}
      style={{ background: 'none', border: 0, borderBottom: ativa ? '3px solid var(--s-link)' : '3px solid transparent', padding, fontSize: 14, fontWeight: ativa ? 600 : 400, color: 'var(--s-text)', cursor: 'pointer' }}
    >
      {children}
    </button>
  );
}
