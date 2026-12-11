import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { AbaBotao, proximaAbaDe } from './AbaBotao';

const IDS = ['a', 'b', 'c'] as const;

describe('proximaAbaDe', () => {
  it('anda para a direita e volta ao início no fim', () => {
    expect(proximaAbaDe(IDS, 'a', 'ArrowRight')).toBe('b');
    expect(proximaAbaDe(IDS, 'c', 'ArrowRight')).toBe('a');
  });

  it('anda para a esquerda e volta ao fim no início', () => {
    expect(proximaAbaDe(IDS, 'b', 'ArrowLeft')).toBe('a');
    expect(proximaAbaDe(IDS, 'a', 'ArrowLeft')).toBe('c');
  });

  it('Home e End vão às pontas; outra tecla não navega', () => {
    expect(proximaAbaDe(IDS, 'b', 'Home')).toBe('a');
    expect(proximaAbaDe(IDS, 'b', 'End')).toBe('c');
    expect(proximaAbaDe(IDS, 'b', 'Enter')).toBeNull();
  });
});

describe('AbaBotao', () => {
  it('marca a aba ativa e só ela entra na ordem de tabulação', () => {
    render(<AbaBotao tabId="t" panelId="p" ativa onSelect={() => {}} onKeyDown={() => {}}>Achados</AbaBotao>);
    const aba = screen.getByRole('tab', { name: 'Achados' });
    expect(aba).toHaveAttribute('aria-selected', 'true');
    expect(aba).toHaveAttribute('aria-controls', 'p');
    expect(aba).toHaveAttribute('tabindex', '0');
  });

  it('aba inativa sai da ordem de tabulação e avisa ao ser clicada', () => {
    const onSelect = vi.fn();
    render(<AbaBotao tabId="t" panelId="p" ativa={false} onSelect={onSelect} onKeyDown={() => {}}>Revisão</AbaBotao>);
    const aba = screen.getByRole('tab', { name: 'Revisão' });
    expect(aba).toHaveAttribute('tabindex', '-1');
    fireEvent.click(aba);
    expect(onSelect).toHaveBeenCalledOnce();
  });
});
