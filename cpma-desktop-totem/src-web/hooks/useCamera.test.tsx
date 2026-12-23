import { act, renderHook, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { facialService } from '../services/facialService';
import { MSG_SEM_CAMERA, restricoesDeVideo, useCamera } from './useCamera';

const stop = vi.fn();
const stream = { getTracks: () => [{ stop }] } as unknown as MediaStream;
const getUserMedia = vi.fn();
const enumerateDevices = vi.fn();

beforeEach(() => {
  stop.mockReset();
  getUserMedia.mockReset().mockResolvedValue(stream);
  enumerateDevices.mockReset().mockResolvedValue([
    { kind: 'videoinput', deviceId: 'cam1' },
    { kind: 'audioinput', deviceId: 'mic' },
  ]);
  Object.defineProperty(navigator, 'mediaDevices', { value: { getUserMedia, enumerateDevices }, configurable: true });
  vi.spyOn(facialService, 'checkLocalSidecarHealth').mockResolvedValue(false);
});

afterEach(() => {
  delete (navigator as any).mediaDevices;
});

describe('useCamera', () => {
  it('nenhuma renderizacao mostra a camera pronta antes de ela abrir', async () => {
    const vistos: boolean[] = [];
    renderHook(() => {
      const camera = useCamera(true);
      vistos.push(camera.pronta);
      return camera;
    });
    await waitFor(() => expect(vistos.at(-1)).toBe(true));
    expect(vistos[0]).toBe(false);
  });

  it('inativa nao abre camera nenhuma', async () => {
    const { result } = renderHook(() => useCamera(false));
    expect(result.current.pronta).toBe(false);
    expect(result.current.usarSidecarLocal).toBe(false);
    expect(facialService.checkLocalSidecarHealth).not.toHaveBeenCalled();
  });

  it('com o servico facial local usa o MJPEG dele e captura por ele', async () => {
    vi.mocked(facialService.checkLocalSidecarHealth).mockResolvedValue(true);
    const mjpeg = vi.spyOn(facialService, 'getLocalMjpegStreamUrl').mockReturnValue('http://127.0.0.1:8001/camera/stream');
    const captura = vi.spyOn(facialService, 'captureFromLocalSidecar').mockResolvedValue('QUJD');
    const { result } = renderHook(() => useCamera(true));
    await waitFor(() => expect(result.current.pronta).toBe(true));
    expect(result.current.usarSidecarLocal).toBe(true);
    expect(result.current.streamMjpegUrl).toBe('http://127.0.0.1:8001/camera/stream');
    expect(mjpeg).toHaveBeenCalledWith(0);
    expect(getUserMedia).not.toHaveBeenCalled();
    expect(await result.current.capturar()).toBe('QUJD');
    expect(captura).toHaveBeenCalled();
  });

  it('sem o servico local abre a webcam e lista so as cameras', async () => {
    const { result } = renderHook(() => useCamera(true));
    await waitFor(() => expect(result.current.cameras).toHaveLength(1));
    expect(result.current.pronta).toBe(true);
    expect(result.current.cameras[0].deviceId).toBe('cam1');
    expect(getUserMedia).toHaveBeenCalledWith(restricoesDeVideo(''));
  });

  it('trocar de camera reabre com o dispositivo escolhido', async () => {
    const { result } = renderHook(() => useCamera(true));
    await waitFor(() => expect(result.current.pronta).toBe(true));
    act(() => result.current.setSelectedDeviceId('cam1'));
    await waitFor(() => expect(getUserMedia).toHaveBeenLastCalledWith(restricoesDeVideo('cam1')));
    expect(stop).toHaveBeenCalled();
  });

  it('webcam negada mostra o aviso', async () => {
    getUserMedia.mockRejectedValue(new Error('NotAllowedError'));
    const { result } = renderHook(() => useCamera(true));
    await waitFor(() => expect(result.current.erro).toBe(MSG_SEM_CAMERA));
    expect(result.current.pronta).toBe(false);
  });

  it('o aviso de camera negada nao passa para a pessoa seguinte (B73)', async () => {
    getUserMedia.mockRejectedValue(new Error('NotAllowedError'));
    const { result, rerender } = renderHook(({ ativa }) => useCamera(ativa), { initialProps: { ativa: true } });
    await waitFor(() => expect(result.current.erro).toBe(MSG_SEM_CAMERA));

    rerender({ ativa: false });

    expect(result.current.erro).toBeNull();
  });

  it('falha so ao listar as cameras nao vira aviso de camera inacessivel (B73)', async () => {
    enumerateDevices.mockRejectedValue(new Error('falhou'));
    const { result } = renderHook(() => useCamera(true));

    await waitFor(() => expect(result.current.pronta).toBe(true));
    await act(async () => {});

    expect(result.current.erro).toBeNull();
    expect(result.current.cameras).toEqual([]);
  });

  it('desativar ou desmontar desliga a webcam', async () => {
    const { result, rerender, unmount } = renderHook(({ ativa }) => useCamera(ativa), { initialProps: { ativa: true } });
    await waitFor(() => expect(result.current.pronta).toBe(true));
    rerender({ ativa: false });
    expect(stop).toHaveBeenCalledTimes(1);
    expect(result.current.pronta).toBe(false);
    unmount();
  });

  it('desmontar antes da webcam abrir fecha o stream que chegou atrasado', async () => {
    let entregar!: (s: MediaStream) => void;
    getUserMedia.mockReturnValue(new Promise((r) => { entregar = r; }));
    const { unmount } = renderHook(() => useCamera(true));
    await waitFor(() => expect(getUserMedia).toHaveBeenCalled());
    unmount();
    await act(async () => entregar(stream));
    expect(stop).toHaveBeenCalledTimes(1);
    expect(enumerateDevices).not.toHaveBeenCalled();
  });
});

describe('restricoesDeVideo', () => {
  it('sem dispositivo pede a camera frontal; com dispositivo pede exatamente ele', () => {
    expect(restricoesDeVideo('')).toEqual({ video: { width: { ideal: 640 }, height: { ideal: 480 }, facingMode: 'user' }, audio: false });
    expect(restricoesDeVideo('x')).toEqual({ video: { deviceId: { exact: 'x' }, width: { ideal: 640 }, height: { ideal: 480 } }, audio: false });
  });
});
