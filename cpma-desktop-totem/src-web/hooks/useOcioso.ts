import { useEffect, useRef } from 'react';

/**
 * Chama `aoParar` depois de `ms` sem toque, sem tecla e sem mudar `estado` (B72). Quem recebe decide se
 * reinicia: o redutor do totem ignora o aviso durante um envio e no prontuario.
 */
export function useOcioso(estado: unknown, aoParar: () => void, ms: number) {
  const aviso = useRef(aoParar);
  aviso.current = aoParar;

  useEffect(() => {
    const contar = () => setTimeout(() => aviso.current(), ms);
    let timer = contar();
    const recomecar = () => {
      clearTimeout(timer);
      timer = contar();
    };
    window.addEventListener('pointerdown', recomecar);
    window.addEventListener('keydown', recomecar);
    return () => {
      clearTimeout(timer);
      window.removeEventListener('pointerdown', recomecar);
      window.removeEventListener('keydown', recomecar);
    };
  }, [estado, ms]);
}
