const LOCAL_FACIAL_SERVICE_URL = 'http://127.0.0.1:8001';

/** Resposta de GET /camera/capture do cpma-facial-service. */
export interface LocalCaptureResponse {
  success: boolean;
  base64?: string;
  rawBase64?: string;
  faceDetected?: boolean;
  count?: number;
  isLive?: boolean;
  spoofReason?: string | null;
}

export const facialService = {
  /**
   * Verifica se há um cpma-facial-service local rodando na máquina do Totem (porta 8001).
   * Caso não haja, o Totem utiliza automaticamente a webcam via navegador/Electron (WebRTC getUserMedia).
   */
  checkLocalSidecarHealth: async (): Promise<boolean> => {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 1200);
    try {
      const res = await fetch(`${LOCAL_FACIAL_SERVICE_URL}/health`, {
        method: 'GET',
        signal: controller.signal,
      });
      return res.ok;
    } catch {
      return false;
    } finally {
      clearTimeout(timer);
    }
  },

  getLocalMjpegStreamUrl: (cameraIndex = 0): string =>
    `${LOCAL_FACIAL_SERVICE_URL}/camera/stream?camera_index=${cameraIndex}&t=${Date.now()}`,

  /** Foto do ultimo quadro do video (o servico usa sempre a webcam 0), em base64 puro. */
  captureFromLocalSidecar: async (): Promise<string> => {
    const res = await fetch(`${LOCAL_FACIAL_SERVICE_URL}/camera/capture`, { method: 'GET' });
    if (!res.ok) {
      const errBody = await res.json().catch(() => ({}));
      throw new Error(
        errBody.detail || errBody.message || 'Falha ao capturar frame da câmera no serviço local.',
      );
    }
    const data: LocalCaptureResponse = await res.json();
    if (!data.rawBase64) {
      throw new Error('Imagem vazia retornada pela câmera.');
    }
    return data.rawBase64;
  },
};
