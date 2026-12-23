import { useCallback, useEffect, useRef, useState } from 'react';
import { facialService } from '../services/facialService';

export const MSG_SEM_CAMERA = 'Não foi possível acessar a câmera deste terminal. Verifique se a webcam está conectada.';

/**
 * Camera do quiosque enquanto `ativa`: usa o cpma-facial-service local (video MJPEG e foto pela porta 8001)
 * quando ele responde; senao, a webcam pelo navegador (getUserMedia). Ao desativar, solta a webcam.
 */
export function useCamera(ativa: boolean) {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const [usarSidecarLocal, setUsarSidecarLocal] = useState(false);
  const [streamMjpegUrl, setStreamMjpegUrl] = useState('');
  const [cameras, setCameras] = useState<MediaDeviceInfo[]>([]);
  const [selectedDeviceId, setSelectedDeviceId] = useState('');
  const [pronta, setPronta] = useState(false);
  const [erro, setErro] = useState<string | null>(null);

  const parar = useCallback(() => {
    streamRef.current?.getTracks().forEach((track) => track.stop());
    streamRef.current = null;
    setPronta(false);
  }, []);

  useEffect(() => {
    if (!ativa) {
      // O aviso era da pessoa que estava na camera: nao fica para a seguinte (B73).
      parar();
      setErro(null);
      return;
    }
    let cancelado = false;

    const iniciar = async () => {
      setErro(null);
      setPronta(false);
      const sidecarAtivo = await facialService.checkLocalSidecarHealth();
      if (cancelado) return;
      setUsarSidecarLocal(sidecarAtivo);
      if (sidecarAtivo) {
        setStreamMjpegUrl(facialService.getLocalMjpegStreamUrl(0));
        setPronta(true);
        return;
      }
      try {
        const stream = await abrirWebcam(selectedDeviceId, videoRef.current, () => cancelado);
        if (!stream) return;
        streamRef.current = stream;
        setPronta(true);
      } catch {
        setErro(MSG_SEM_CAMERA);
        return;
      }
      const lista = await camerasDeVideo();
      if (!cancelado) setCameras(lista);
    };

    iniciar();
    return () => {
      cancelado = true;
      parar();
    };
  }, [ativa, selectedDeviceId, parar]);

  /** Foto em base64 puro (sem o prefixo data:). */
  const capturar = useCallback(async (): Promise<string> => {
    if (usarSidecarLocal) {
      return facialService.captureFromLocalSidecar();
    }
    return quadroDoVideo(videoRef.current);
  }, [usarSidecarLocal]);

  return {
    videoRef,
    usarSidecarLocal,
    streamMjpegUrl,
    cameras,
    selectedDeviceId,
    setSelectedDeviceId,
    pronta,
    erro,
    capturar,
    parar,
  };
}

/** Abre a webcam no video. Se a tela saiu da camera enquanto ela abria, fecha o stream e devolve null. */
async function abrirWebcam(deviceId: string, video: HTMLVideoElement | null, cancelado: () => boolean): Promise<MediaStream | null> {
  const stream = await navigator.mediaDevices.getUserMedia(restricoesDeVideo(deviceId));
  if (cancelado()) {
    stream.getTracks().forEach((t) => t.stop());
    return null;
  }
  if (video) {
    video.srcObject = stream;
    await video.play().catch(() => {});
  }
  return stream;
}

/** Cameras para escolher. A camera ja abriu: sem a lista, so nao da para trocar de camera (B73). */
async function camerasDeVideo(): Promise<MediaDeviceInfo[]> {
  try {
    const dispositivos = await navigator.mediaDevices.enumerateDevices();
    return dispositivos.filter((d) => d.kind === 'videoinput');
  } catch {
    return [];
  }
}

export function restricoesDeVideo(deviceId: string): MediaStreamConstraints {
  const tamanho = { width: { ideal: 640 }, height: { ideal: 480 } };
  return {
    video: deviceId ? { deviceId: { exact: deviceId }, ...tamanho } : { ...tamanho, facingMode: 'user' },
    audio: false,
  };
}

export function quadroDoVideo(video: HTMLVideoElement | null): string {
  if (!video || video.readyState < 2) {
    throw new Error('A câmera ainda não está pronta para captura.');
  }
  const canvas = document.createElement('canvas');
  canvas.width = video.videoWidth || 640;
  canvas.height = video.videoHeight || 480;
  const ctx = canvas.getContext('2d');
  if (!ctx) throw new Error('Erro ao inicializar captura gráfica.');
  ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
  return canvas.toDataURL('image/jpeg', 0.9).replace(/^data:image\/\w+;base64,/, '');
}
