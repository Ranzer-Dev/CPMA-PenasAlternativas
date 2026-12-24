import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import contrato from '@contracts/prontuario-apenado.json';
import { ProntuarioApenado } from '../types';
import { TotemKioskView } from './TotemKioskView';
import { totemApi } from '../services/totemApi';
import { facialService } from '../services/facialService';

vi.mock('../services/totemApi', () => ({
  totemApi: {
    validarCodigoEtapa1: vi.fn(),
    validarBiometriaEtapa2: vi.fn(),
    carregarProntuarioApenado: vi.fn(),
  },
}));

vi.mock('../services/facialService', () => ({
  facialService: {
    checkLocalSidecarHealth: vi.fn(),
    getLocalMjpegStreamUrl: vi.fn(() => 'http://127.0.0.1:8001/camera/stream'),
    captureFromLocalSidecar: vi.fn(),
  },
}));

const api = vi.mocked(totemApi);
const facial = vi.mocked(facialService);

const PRONTUARIO: ProntuarioApenado = {
  usuario: { ...(contrato.usuario.corpo as any), foto: undefined },
  penas: [
    { pena: contrato.penas.corpo[0] as any, resumo: contrato.resumo.corpo as any, registros: contrato.registros.corpo as any, registrosFalharam: false },
    {
      pena: contrato.penas.corpo[1] as any,
      resumo: { ...(contrato.resumo.corpo as any), penaId: 2, horasTotais: 120, minutosCumpridos: 3000, minutosRestantes: 4200, percentualConcluido: 41.67 },
      registros: [],
      registrosFalharam: false,
    },
  ],
};

function renderizar() {
  return render(
    <TotemKioskView
      config={{ serverIp: '127.0.0.1', serverPort: 8080, terminalId: 'TOTEM-01', terminalKey: 'k' }}
      serverStatus={{ status: 'UP' } as any}
      onOpenConfig={() => {}}
      onRefreshStatus={() => {}}
    />,
  );
}

function digitar(codigo: string) {
  for (const d of codigo) fireEvent.keyDown(document.body, { key: d });
}

async function chegarNaBiometria() {
  renderizar();
  digitar('123456');
  await screen.findByText('Capturar e Consultar Prontuário');
  await waitFor(() => expect(botao('Capturar e Consultar Prontuário').disabled).toBe(false));
}

async function chegarNoProntuario() {
  await chegarNaBiometria();
  fireEvent.click(botao('Capturar e Consultar Prontuário'));
  await screen.findByText('Finalizar Consulta');
}

function botao(texto: string): HTMLButtonElement {
  return screen.getByText(texto).closest('button') as HTMLButtonElement;
}

beforeEach(() => {
  api.validarCodigoEtapa1.mockResolvedValue({ sucesso: true, usuarioNome: 'Jose Pereira' } as any);
  api.validarBiometriaEtapa2.mockResolvedValue({ sucesso: true, usuarioId: 10, tokenSessao: 'jwt' } as any);
  api.carregarProntuarioApenado.mockResolvedValue(PRONTUARIO);
  facial.checkLocalSidecarHealth.mockResolvedValue(true);
  facial.captureFromLocalSidecar.mockResolvedValue('Zm90bw==');
});

afterEach(() => {
  cleanup();
  vi.useRealTimers();
});

describe('Etapa 1: codigo', () => {
  it('o sexto digito envia o codigo e abre a biometria', async () => {
    await chegarNaBiometria();
    expect(api.validarCodigoEtapa1).toHaveBeenCalledTimes(1);
    expect(api.validarCodigoEtapa1).toHaveBeenCalledWith('123456');
  });

  it('teclado: Backspace apaga, Escape limpa, mais de 6 digitos e ignorado', async () => {
    api.validarCodigoEtapa1.mockResolvedValue({ sucesso: false, mensagem: 'Codigo expirado' } as any);
    renderizar();
    digitar('12');
    fireEvent.keyDown(document.body, { key: 'Escape' });
    digitar('99');
    fireEvent.keyDown(document.body, { key: 'Backspace' });
    digitar('123456');
    await screen.findByText('Codigo expirado');
    expect(api.validarCodigoEtapa1).toHaveBeenCalledWith('912345');
  });

  it('codigo recusado mostra a mensagem, limpa o codigo e continua na etapa 1', async () => {
    api.validarCodigoEtapa1.mockResolvedValue({ sucesso: false, mensagem: 'Codigo expirado' } as any);
    renderizar();
    digitar('123456');
    await screen.findByText('Codigo expirado');
    expect(screen.getByText(/Etapa 1 de 3/)).toBeTruthy();
    digitar('654321');
    await waitFor(() => expect(api.validarCodigoEtapa1).toHaveBeenLastCalledWith('654321'));
  });

  it('recusa sem mensagem usa o texto padrao', async () => {
    api.validarCodigoEtapa1.mockResolvedValue({ sucesso: false } as any);
    renderizar();
    digitar('123456');
    await screen.findByText('Código inválido, expirado ou já utilizado.');
  });

  it('falha de rede mostra a mensagem do erro', async () => {
    api.validarCodigoEtapa1.mockRejectedValue(new Error('Sem conexão com o PC do Delegado'));
    renderizar();
    digitar('123456');
    await screen.findByText('Sem conexão com o PC do Delegado');
  });
});

describe('Etapa 2: biometria', () => {
  it('captura pelo servico local, valida com o codigo e carrega o prontuario com o token', async () => {
    await chegarNoProntuario();
    expect(api.validarBiometriaEtapa2).toHaveBeenCalledWith('123456', 'Zm90bw==');
    expect(api.carregarProntuarioApenado).toHaveBeenCalledWith(10, 'jwt');
    expect(screen.getByText('Jose Pereira')).toBeTruthy();
  });

  it('biometria recusada mostra a mensagem e continua na etapa 2', async () => {
    api.validarBiometriaEtapa2.mockResolvedValue({ sucesso: false, mensagem: 'Rosto nao confere' } as any);
    await chegarNaBiometria();
    fireEvent.click(botao('Capturar e Consultar Prontuário'));
    await screen.findByText('Rosto nao confere');
    expect(screen.getByText('Capturar e Consultar Prontuário')).toBeTruthy();
    expect(api.carregarProntuarioApenado).not.toHaveBeenCalled();
  });

  it('autorizada sem token e tratada como recusa', async () => {
    api.validarBiometriaEtapa2.mockResolvedValue({ sucesso: true, usuarioId: 10 } as any);
    await chegarNaBiometria();
    fireEvent.click(botao('Capturar e Consultar Prontuário'));
    await screen.findByText(/Biometria facial não reconhecida/);
  });

  it('erro na captura mostra a mensagem', async () => {
    facial.captureFromLocalSidecar.mockRejectedValue(new Error('Nao foi possivel acessar a webcam local.'));
    await chegarNaBiometria();
    fireEvent.click(botao('Capturar e Consultar Prontuário'));
    await screen.findByText('Nao foi possivel acessar a webcam local.');
  });

  it('sem servico local e sem webcam, avisa que a camera nao esta acessivel', async () => {
    facial.checkLocalSidecarHealth.mockResolvedValue(false);
    vi.stubGlobal('navigator', { ...navigator, mediaDevices: { getUserMedia: vi.fn().mockRejectedValue(new Error('NotFound')) } });
    renderizar();
    digitar('123456');
    await screen.findByText(/Não foi possível acessar a câmera deste terminal/);
    expect(botao('Capturar e Consultar Prontuário').disabled).toBe(true);
  });

  it('cancelar volta ao inicio', async () => {
    await chegarNaBiometria();
    fireEvent.click(botao('Cancelar / Voltar ao Início'));
    expect(screen.getByText(/Etapa 1 de 3/)).toBeTruthy();
  });
});

describe('Etapa 3: prontuario', () => {
  it('mostra os dados do contrato', async () => {
    await chegarNoProntuario();
    expect(screen.getByText('PENA-010')).toBeTruthy();
    expect(screen.getAllByText('Escola Estadual Votorantim').length).toBeGreaterThan(0);
    expect(screen.getByText('26.2%')).toBeTruthy();
    expect(screen.getByText(/2 registros/)).toBeTruthy();
    expect(screen.getByText('17:00')).toBeTruthy();
  });

  it('com duas penas, mostra as horas de cada uma', async () => {
    await chegarNoProntuario();
    expect(screen.getByText('52h30')).toBeTruthy();

    fireEvent.click(botao('Início 10/01/2022 • 120h'));
    expect(screen.getByText('50h')).toBeTruthy();
    expect(screen.getAllByText('CRAS Centro').length).toBeGreaterThan(0);
    expect(screen.getByText(/0 registros/)).toBeTruthy();
    expect(screen.queryByText('52h30')).toBeNull();
  });

  it('com uma pena so nao pede escolha; sem pena, avisa', async () => {
    api.carregarProntuarioApenado.mockResolvedValue({ ...PRONTUARIO, penas: PRONTUARIO.penas.slice(0, 1) });
    await chegarNoProntuario();
    expect(screen.queryByText(/Toque para ver/)).toBeNull();
    cleanup();

    api.carregarProntuarioApenado.mockResolvedValue({ ...PRONTUARIO, penas: [] });
    await chegarNoProntuario();
    expect(screen.getByText('Nenhuma pena ativa vinculada')).toBeTruthy();
  });

  it('finalizar volta ao inicio', async () => {
    await chegarNoProntuario();
    fireEvent.click(botao('Finalizar Consulta'));
    expect(screen.getByText(/Etapa 1 de 3/)).toBeTruthy();
  });

  it('encerra sozinho em 45 s; +30 s estende ate no maximo 90 s', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    await chegarNoProntuario();
    expect(screen.getByText('Encerramento automático em 45s')).toBeTruthy();

    fireEvent.click(botao('+30s'));
    expect(screen.getByText('Encerramento automático em 75s')).toBeTruthy();
    fireEvent.click(botao('+30s'));
    expect(screen.getByText('Encerramento automático em 90s')).toBeTruthy();

    act(() => { vi.advanceTimersByTime(89_000); });
    expect(screen.getByText('Encerramento automático em 1s')).toBeTruthy();
    act(() => { vi.advanceTimersByTime(1_000); });
    expect(screen.getByText(/Etapa 1 de 3/)).toBeTruthy();
  });
});

describe('ninguem mexe nas etapas 1 e 2 (B72)', () => {
  it('em 60 s sem toque, a biometria volta ao inicio e o nome some', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    await chegarNaBiometria();
    expect(screen.getByText(/Jose Pereira/)).toBeTruthy();

    act(() => { vi.advanceTimersByTime(59_000); });
    fireEvent.pointerDown(document.body);
    act(() => { vi.advanceTimersByTime(59_000); });
    expect(screen.getByText(/Jose Pereira/)).toBeTruthy();

    act(() => { vi.advanceTimersByTime(1_000); });
    expect(screen.getByText(/Etapa 1 de 3/)).toBeTruthy();
    expect(screen.queryByText(/Jose Pereira/)).toBeNull();
  });

  it('digitos deixados na etapa 1 somem em 60 s', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    renderizar();
    digitar('123');
    expect(botao('Limpar').disabled).toBe(false);

    act(() => { vi.advanceTimersByTime(59_999); });
    expect(botao('Limpar').disabled).toBe(false);
    act(() => { vi.advanceTimersByTime(1); });

    expect(botao('Limpar').disabled).toBe(true);
  });

  it('enquanto o servidor confere a foto, nao reinicia', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    let responder: (v: any) => void = () => {};
    api.validarBiometriaEtapa2.mockReturnValue(new Promise((r) => { responder = r; }));
    await chegarNaBiometria();
    fireEvent.click(botao('Capturar e Consultar Prontuário'));
    await waitFor(() => expect(api.validarBiometriaEtapa2).toHaveBeenCalled());

    act(() => { vi.advanceTimersByTime(120_000); });
    await act(async () => { responder({ sucesso: true, usuarioId: 10, tokenSessao: 'jwt' }); });

    expect(await screen.findByText('Finalizar Consulta')).toBeTruthy();
  });
});

describe('rosto aceito e prontuario que nao carregou (B14)', () => {
  it('tentar de novo carrega so o prontuario, sem gastar outra biometria', async () => {
    api.carregarProntuarioApenado.mockRejectedValueOnce(new Error('timeout')).mockResolvedValue(PRONTUARIO);
    api.validarBiometriaEtapa2
      .mockResolvedValueOnce({ sucesso: true, usuarioId: 10, tokenSessao: 'jwt' } as any)
      .mockRejectedValue(new Error('O codigo de acesso informado e invalido ou expirou.'));
    await chegarNaBiometria();
    fireEvent.click(botao('Capturar e Consultar Prontuário'));
    await screen.findByText(/rosto foi confirmado/i);
    fireEvent.click(botao('Capturar e Consultar Prontuário'));
    await screen.findByText('Finalizar Consulta');
    expect(api.validarBiometriaEtapa2).toHaveBeenCalledTimes(1);
    expect(api.carregarProntuarioApenado).toHaveBeenCalledTimes(2);
    expect(api.carregarProntuarioApenado).toHaveBeenLastCalledWith(10, 'jwt');
  });

  it('cancelar depois da falha esquece a sessao: a proxima pessoa passa pela biometria', async () => {
    api.carregarProntuarioApenado.mockRejectedValueOnce(new Error('timeout')).mockResolvedValue(PRONTUARIO);
    await chegarNaBiometria();
    fireEvent.click(botao('Capturar e Consultar Prontuário'));
    await screen.findByText(/rosto foi confirmado/i);
    fireEvent.click(botao('Cancelar / Voltar ao Início'));
    await screen.findByText(/Etapa 1 de 3/);

    digitar('654321');
    await screen.findByText('Capturar e Consultar Prontuário');
    await waitFor(() => expect(botao('Capturar e Consultar Prontuário').disabled).toBe(false));
    fireEvent.click(botao('Capturar e Consultar Prontuário'));
    await screen.findByText('Finalizar Consulta');
    expect(api.validarBiometriaEtapa2).toHaveBeenCalledTimes(2);
  });
});
