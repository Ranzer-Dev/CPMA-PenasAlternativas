/** Lado maior da foto enviada ao servidor. Basta para o reconhecimento e fica bem abaixo do limite de 2 MB. */
const LADO_MAXIMO = 640;

/**
 * Foto carregada de arquivo vira JPEG com o lado maior de no maximo 640 px (B46). Uma foto de celular passa de
 * megabytes para dezenas de KB. Se o arquivo nao for imagem, segue como veio: o servidor recusa com o motivo.
 */
export function reduzirFoto(dataUrl: string): Promise<string> {
  return new Promise((resolve) => {
    const img = new Image();
    img.onerror = () => resolve(dataUrl);
    img.onload = () => {
      const escala = Math.min(1, LADO_MAXIMO / Math.max(img.naturalWidth, img.naturalHeight));
      const largura = Math.round(img.naturalWidth * escala);
      const altura = Math.round(img.naturalHeight * escala);
      const canvas = document.createElement('canvas');
      canvas.width = largura;
      canvas.height = altura;
      const ctx = canvas.getContext('2d');
      if (!ctx || !largura || !altura) {
        resolve(dataUrl);
        return;
      }
      ctx.drawImage(img, 0, 0, largura, altura);
      resolve(canvas.toDataURL('image/jpeg', 0.85));
    };
    img.src = dataUrl;
  });
}
