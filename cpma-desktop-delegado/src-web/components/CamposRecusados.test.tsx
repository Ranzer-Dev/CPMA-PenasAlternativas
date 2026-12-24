import { cleanup, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it } from 'vitest';
import { CamposRecusados } from './CamposRecusados';

afterEach(() => cleanup());

describe('CamposRecusados (B85)', () => {
  it('sem campo recusado, nao mostra a caixa vermelha vazia', () => {
    const { container } = render(<CamposRecusados erros={{}} rotulos={{ nome: 'Nome' }} />);
    expect(container.innerHTML).toBe('');
  });

  it('usa o nome da tela; campo sem rotulo aparece com o nome do pedido', () => {
    render(<CamposRecusados erros={{ nome: 'obrigatorio', extra: 'invalido' }} rotulos={{ nome: 'Nome' }} />);
    expect(screen.getByText('Nome: obrigatorio')).toBeTruthy();
    expect(screen.getByText('extra: invalido')).toBeTruthy();
  });
});
