import { RefObject, useCallback, useEffect, useRef } from 'react';

// Webcam das telas do painel. O stream fica num ref proprio, e nao so no <video>:
// ao sair da tela o React desliga o ref do <video> antes da limpeza, e a camera
// ficava ligada ate fechar o programa (B39). Permissao que chega depois de
// "parar" e desligada na hora.
export function useWebcam(videoRef: RefObject<HTMLVideoElement | null>, video: MediaTrackConstraints) {
  const streamRef = useRef<MediaStream | null>(null);
  const pedidoRef = useRef(0);

  const parar = useCallback(() => {
    pedidoRef.current += 1;
    streamRef.current?.getTracks().forEach((t) => t.stop());
    streamRef.current = null;
    if (videoRef.current) videoRef.current.srcObject = null;
  }, [videoRef]);

  /** Liga a camera. Recusa da permissao vira excecao; pedido cancelado devolve false. */
  const ligar = useCallback(async (): Promise<boolean> => {
    parar();
    const pedido = pedidoRef.current;
    const stream = await navigator.mediaDevices.getUserMedia({ video });
    if (pedido !== pedidoRef.current) {
      stream.getTracks().forEach((t) => t.stop());
      return false;
    }
    streamRef.current = stream;
    if (videoRef.current) {
      videoRef.current.srcObject = stream;
      videoRef.current.play();
    }
    return true;
  }, [parar, videoRef]);

  useEffect(() => parar, [parar]);

  return { ligar, parar };
}
