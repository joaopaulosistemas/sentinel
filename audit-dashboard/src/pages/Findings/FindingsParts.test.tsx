import { fireEvent, render, screen } from '@testing-library/react';
import { useState } from 'react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import { abaPanelId, nextAba, TabBar, type AbaId } from './FindingsParts';

function Harness({ inicial = 'achados' }: { inicial?: AbaId }) {
  const [aba, setAba] = useState<AbaId>(inicial);
  return (
    <MemoryRouter>
      <TabBar aba={aba} onSelect={setAba} />
      <div role="tabpanel" id={abaPanelId(aba)} aria-labelledby={`aba-${aba}`}>{aba}</div>
    </MemoryRouter>
  );
}

const tab = (nome: RegExp) => screen.getByRole('tab', { name: nome });

describe('TabBar: padrão ARIA de tabs', () => {
  it('liga cada aba ao seu painel por aria-controls', () => {
    render(<Harness />);
    expect(tab(/Achados/)).toHaveAttribute('aria-controls', 'painel-aba-achados');
    expect(tab(/Revisão/)).toHaveAttribute('aria-controls', 'painel-aba-revisao');
    expect(tab(/Reauditoria/)).toHaveAttribute('aria-controls', 'painel-aba-reauditoria');
  });

  it('o painel ativo é nomeado pela aba ativa', () => {
    render(<Harness inicial="revisao" />);
    const painel = screen.getByRole('tabpanel');
    expect(painel).toHaveAttribute('id', tab(/Revisão/).getAttribute('aria-controls'));
    expect(painel).toHaveAccessibleName('Revisão do Claude');
  });

  it('roving tabindex: só a aba ativa entra na sequência do Tab', () => {
    render(<Harness />);
    expect(tab(/Achados/)).toHaveAttribute('tabindex', '0');
    expect(tab(/Revisão/)).toHaveAttribute('tabindex', '-1');
    expect(tab(/Reauditoria/)).toHaveAttribute('tabindex', '-1');
  });

  it('seta para a direita troca de aba, move o foco e dá a volta no fim', () => {
    render(<Harness />);
    tab(/Achados/).focus();
    fireEvent.keyDown(tab(/Achados/), { key: 'ArrowRight' });
    expect(tab(/Revisão/)).toHaveAttribute('aria-selected', 'true');
    expect(tab(/Revisão/)).toHaveFocus();
    expect(tab(/Revisão/)).toHaveAttribute('tabindex', '0');
    expect(tab(/Achados/)).toHaveAttribute('tabindex', '-1');
    fireEvent.keyDown(tab(/Revisão/), { key: 'ArrowRight' });
    fireEvent.keyDown(tab(/Reauditoria/), { key: 'ArrowRight' });
    expect(tab(/Achados/)).toHaveFocus();
  });

  it('seta para a esquerda volta e dá a volta no começo', () => {
    render(<Harness />);
    tab(/Achados/).focus();
    fireEvent.keyDown(tab(/Achados/), { key: 'ArrowLeft' });
    expect(tab(/Reauditoria/)).toHaveAttribute('aria-selected', 'true');
    expect(tab(/Reauditoria/)).toHaveFocus();
  });

  it('Home e End vão para a primeira e a última aba', () => {
    render(<Harness inicial="revisao" />);
    tab(/Revisão/).focus();
    fireEvent.keyDown(tab(/Revisão/), { key: 'End' });
    expect(tab(/Reauditoria/)).toHaveFocus();
    fireEvent.keyDown(tab(/Reauditoria/), { key: 'Home' });
    expect(tab(/Achados/)).toHaveFocus();
    expect(tab(/Achados/)).toHaveAttribute('aria-selected', 'true');
  });

  it('outras teclas não trocam de aba', () => {
    render(<Harness />);
    tab(/Achados/).focus();
    fireEvent.keyDown(tab(/Achados/), { key: 'a' });
    expect(tab(/Achados/)).toHaveAttribute('aria-selected', 'true');
    expect(nextAba('achados', 'Enter')).toBeNull();
  });
});
