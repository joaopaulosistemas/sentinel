import React from 'react';

// ok: sentinel-react-componente-classe
export function Saudacao({ nome }: { nome: string }) {
  // ok: sentinel-react-dangerously
  return <p>{nome}</p>;
}

export function LinksSeguros({ url }: { url: string }) {
  // ok: sentinel-react-target-blank-sem-noopener
  const a = <a href={url} target="_blank" rel="noopener noreferrer">externo</a>;
  // ok: sentinel-react-target-blank-sem-noopener
  const b = <a href="https://exemplo.com/fixo" target="_blank">fixo</a>;
  // ok: sentinel-react-target-blank-sem-noopener
  const c = <a href={url}>mesma aba</a>;
  return [a, b, c];
}

// Error boundary: o React só oferece getDerivedStateFromError/componentDidCatch em classe.
// ok: sentinel-react-componente-classe
export class Fronteira extends React.Component<{ children: React.ReactNode }, { erro: boolean }> {
  state = { erro: false };

  static getDerivedStateFromError() {
    return { erro: true };
  }

  render() {
    return this.state.erro ? <p>Falhou</p> : this.props.children;
  }
}

// ok: sentinel-react-componente-classe
export class Registrador extends React.PureComponent<{ children: React.ReactNode }> {
  componentDidCatch(erro: Error) {
    console.error(erro);
  }

  render() {
    return this.props.children;
  }
}

export function ComentarioComTermo({ nome }: { nome: string }) {
  // ok: sentinel-react-dangerously
  // Não use dangerouslySetInnerHTML para renderizar o nome: texto simples basta.
  return <p>{nome}</p>;
}
