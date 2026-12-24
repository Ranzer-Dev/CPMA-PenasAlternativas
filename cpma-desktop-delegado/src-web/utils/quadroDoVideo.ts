/** HAVE_CURRENT_DATA: o video ja tem um quadro para desenhar. */
const TEM_QUADRO = 2;

/**
 * Foto quadrada do video, em JPEG, recortada no centro (B84). null se o video ainda nao tem imagem: antes
 * saia uma foto preta, e o 640x480 da camera era esticado para 400x400, achatando o rosto.
 */
export function quadroDoVideo(video: HTMLVideoElement | null, lado = 400): string | null {
  if (!video || video.readyState < TEM_QUADRO || !video.videoWidth || !video.videoHeight) return null;
  const corte = Math.min(video.videoWidth, video.videoHeight);
  const canvas = document.createElement('canvas');
  canvas.width = lado;
  canvas.height = lado;
  const ctx = canvas.getContext('2d');
  if (!ctx) return null;
  ctx.drawImage(video, (video.videoWidth - corte) / 2, (video.videoHeight - corte) / 2, corte, corte, 0, 0, lado, lado);
  return canvas.toDataURL('image/jpeg', 0.85);
}
