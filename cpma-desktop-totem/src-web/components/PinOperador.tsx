import React, { useCallback, useEffect, useState } from 'react';
import { Lock } from 'lucide-react';
import { TecladoNumerico } from './TecladoNumerico';

const TAMANHO_PIN = 6;
const FECHA_SOZINHO_MS = 30_000;

interface PinOperadorProps {
  modo: 'entrar' | 'definir';
  onPronto: () => void;
  /** Ausente na primeira abertura do totem: sem PIN definido, nao ha como seguir. */
  onCancelar?: () => void;
}

export const PinOperador: React.FC<PinOperadorProps> = ({ modo, onPronto, onCancelar }) => {
  const [pin, setPin] = useState('');
  const [primeiro, setPrimeiro] = useState<string | null>(null);
  const [erro, setErro] = useState<string | null>(null);

  const digitar = useCallback((d: string) => {
    setErro(null);
    setPin((p) => (p.length < TAMANHO_PIN ? p + d : p));
  }, []);
  const apagar = useCallback(() => setPin((p) => p.slice(0, -1)), []);

  // Teclado fisico, se houver. Na captura, para o digito nao cair tambem no codigo do apenado, atras desta janela.
  useEffect(() => {
    const aoTeclar = (e: KeyboardEvent) => {
      if (e.ctrlKey || e.altKey || e.metaKey) return;
      if (/^[0-9]$/.test(e.key)) digitar(e.key);
      else if (e.key === 'Backspace') apagar();
      else if (e.key === 'Escape') onCancelar?.();
      else return;
      e.preventDefault();
      e.stopImmediatePropagation();
    };
    window.addEventListener('keydown', aoTeclar, true);
    return () => window.removeEventListener('keydown', aoTeclar, true);
  }, [digitar, apagar, onCancelar]);

  // Quem abriu por engano e foi embora nao deixa o totem preso aqui.
  useEffect(() => {
    if (modo !== 'entrar' || !onCancelar) return;
    const timer = setTimeout(onCancelar, FECHA_SOZINHO_MS);
    return () => clearTimeout(timer);
  }, [modo, pin, onCancelar]);

  useEffect(() => {
    if (pin.length !== TAMANHO_PIN) return;
    setPin('');
    if (modo === 'definir' && primeiro === null) {
      setPrimeiro(pin);
      return;
    }
    if (modo === 'definir' && primeiro !== pin) {
      setPrimeiro(null);
      setErro('Os dois PINs são diferentes. Digite de novo.');
      return;
    }
    const operador = window.electronAPI!.operador;
    (modo === 'definir' ? operador.definirPin(pin) : operador.entrar(pin))
      .then((r) => {
        if (r.ok) return onPronto();
        setPrimeiro(null);
        setErro(r.motivo || 'PIN recusado.');
      })
      .catch(() => setErro('Não foi possível conferir o PIN.'));
  }, [pin, modo, primeiro, onPronto]);

  const titulo = modo === 'entrar' ? 'PIN do operador' : primeiro ? 'Repita o PIN' : 'Crie o PIN do operador';
  return (
    <div role="dialog" aria-modal="true" aria-label={titulo} className="fixed inset-0 z-[60] flex items-center justify-center bg-slate-950/95 p-4 no-print">
      <div className="w-full max-w-sm rounded-2xl border border-slate-700 bg-slate-900 p-6 space-y-5 text-center text-slate-100">
        <Lock className="mx-auto h-8 w-8 text-blue-400" />
        <div className="space-y-1">
          <h2 className="text-xl font-bold">{titulo}</h2>
          <p className="text-sm text-slate-400">
            {modo === 'entrar' ? 'Área do operador do totem.' : '6 números. Ele abre a configuração e fecha o totem: guarde-o com a equipe.'}
          </p>
        </div>
        <div aria-label={`${pin.length} de ${TAMANHO_PIN} dígitos`} className="flex justify-center gap-3">
          {Array.from({ length: TAMANHO_PIN }, (_, i) => (
            <span key={i} className={`h-4 w-4 rounded-full border ${i < pin.length ? 'border-blue-400 bg-blue-400' : 'border-slate-600'}`} />
          ))}
        </div>
        {erro && <p role="alert" className="text-sm font-semibold text-rose-300">{erro}</p>}
        <TecladoNumerico onTecla={digitar} onApagar={apagar} />
        {onCancelar && (
          <button type="button" onClick={onCancelar} className="w-full rounded-xl border border-slate-700 bg-slate-800 py-3 text-sm font-medium text-slate-300 hover:bg-slate-700">
            Cancelar
          </button>
        )}
      </div>
    </div>
  );
};
