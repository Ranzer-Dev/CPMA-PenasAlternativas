import React from 'react';
import { Delete } from 'lucide-react';

interface TecladoNumericoProps {
  onTecla: (tecla: string) => void;
  onApagar: () => void;
  /** Mostra a tecla de ponto, para digitar IP. */
  ponto?: boolean;
}

const TECLA = 'h-14 rounded-xl border border-slate-700 bg-slate-800 text-xl font-bold text-white hover:bg-slate-700 active:scale-95 transition flex items-center justify-center';

/** Teclado na tela, para totem sem teclado fisico. */
export const TecladoNumerico: React.FC<TecladoNumericoProps> = ({ onTecla, onApagar, ponto = false }) => (
  <div className="grid grid-cols-3 gap-2" role="group" aria-label="Teclado numérico">
    {['1', '2', '3', '4', '5', '6', '7', '8', '9'].map((n) => (
      <button key={n} type="button" className={TECLA} onClick={() => onTecla(n)}>{n}</button>
    ))}
    {ponto ? <button type="button" className={TECLA} aria-label="Ponto" onClick={() => onTecla('.')}>.</button> : <span />}
    <button type="button" className={TECLA} onClick={() => onTecla('0')}>0</button>
    <button type="button" className={TECLA} aria-label="Apagar" onClick={onApagar}><Delete className="h-5 w-5" /></button>
  </div>
);
