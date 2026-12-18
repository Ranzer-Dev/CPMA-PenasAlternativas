import React from 'react';
import { KeyRound, AlertTriangle, WifiOff, Delete, RotateCcw, ArrowRight, RefreshCw } from 'lucide-react';
import { TotemConfig } from '../types';

export interface EtapaPinProps {
  pin: string;
  loading: boolean;
  erro: string | null;
  online: boolean;
  config: TotemConfig;
  onOpenConfig: () => void;
  onDigito: (digito: string) => void;
  onApagar: () => void;
  onLimpar: () => void;
  onConfirmar: (codigo: string) => void;
}

export const EtapaPin: React.FC<EtapaPinProps> = ({ pin, loading, erro, online, config, onOpenConfig, onDigito, onApagar, onLimpar, onConfirmar }) => {
  return (
    <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-center">
      {/* Coluna Esquerda: Instruções e Slots do PIN */}
      <div className="lg:col-span-7 space-y-6">
        <div className="space-y-2">
          <span className="inline-flex items-center gap-2 rounded-full border border-blue-500/30 bg-blue-500/10 px-3.5 py-1 text-xs font-bold uppercase tracking-wider text-blue-300">
            <KeyRound className="h-3.5 w-3.5" /> Etapa 1 de 3 • Identificação por Código
          </span>
          <h2 className="text-3xl font-extrabold text-white leading-tight">
            Digite seu Código de Acesso de 6 dígitos
          </h2>
          <p className="text-slate-300 text-base">
            Insira o código temporário fornecido pelo agente na recepção da Delegacia para
            iniciar sua consulta de horas cumpridas.
          </p>
        </div>

        {/* Visor de 6 dígitos */}
        <div className="grid grid-cols-6 gap-3 max-w-lg">
          {[0, 1, 2, 3, 4, 5].map((index) => {
            const char = pin[index] || '';
            const isCurrent = index === pin.length;
            return (
              <div
                key={index}
                className={`h-20 rounded-2xl border-2 flex items-center justify-center text-4xl font-mono font-extrabold transition-all ${
                  char
                    ? 'border-blue-500 bg-blue-950/40 text-white shadow-lg shadow-blue-900/20'
                    : isCurrent
                    ? 'border-blue-400/70 bg-slate-900/90 text-slate-400 ring-4 ring-blue-500/15'
                    : 'border-slate-800 bg-slate-900/50 text-slate-600'
                }`}
              >
                {char || '•'}
              </div>
            );
          })}
        </div>

        {erro && (
          <div className="rounded-2xl border border-rose-500/40 bg-rose-950/40 p-4 text-rose-200 flex items-start gap-3">
            <AlertTriangle className="h-6 w-6 text-rose-400 shrink-0 mt-0.5" />
            <div>
              <p className="font-bold text-sm">Acesso não autorizado</p>
              <p className="text-sm opacity-90">{erro}</p>
            </div>
          </div>
        )}

        {!online && (
          <div className="rounded-2xl border border-amber-500/40 bg-amber-950/30 p-4 text-amber-200 flex items-center justify-between gap-4">
            <div className="flex items-start gap-3">
              <WifiOff className="h-6 w-6 text-amber-400 shrink-0 mt-0.5" />
              <div>
                <p className="font-bold text-sm">
                  Servidor da Delegacia indisponível ({config.serverIp}:{config.serverPort})
                </p>
                <p className="text-xs opacity-90">
                  Verifique se o cabo de rede está conectado e se o sistema no PC do Delegado
                  está aberto.
                </p>
              </div>
            </div>
            <button
              type="button"
              onClick={onOpenConfig}
              className="shrink-0 rounded-xl bg-amber-500/20 border border-amber-400/40 px-3.5 py-2 text-xs font-bold text-amber-200 hover:bg-amber-500/30"
            >
              Configurar IP
            </button>
          </div>
        )}

        <div className="rounded-2xl border border-slate-800/90 bg-slate-900/50 p-4 text-xs text-slate-400 space-y-1">
          <p className="font-semibold text-slate-200">Como funciona sua consulta:</p>
          <p>1. Digite o código de 6 dígitos emitido pelo Delegado ou Agente.</p>
          <p>2. Olhe para a câmera do Totem para confirmar sua identidade facial.</p>
          <p>3. Consulte ou imprima seu extrato atualizado de cumprimento de pena.</p>
        </div>
      </div>

      {/* Coluna Direita: Teclado Numérico Touch (Kiosk) */}
      <div className="lg:col-span-5">
        <div className="rounded-3xl border border-slate-800 bg-slate-900/80 p-6 shadow-2xl space-y-4">
          <div className="grid grid-cols-3 gap-3">
            {['1', '2', '3', '4', '5', '6', '7', '8', '9'].map((num) => (
              <button
                key={num}
                type="button"
                disabled={loading || pin.length >= 6}
                onClick={() => onDigito(num)}
                className="h-18 rounded-2xl border border-slate-700/80 bg-slate-800/90 hover:bg-slate-700 active:scale-95 text-2xl font-extrabold text-white shadow transition disabled:opacity-50"
              >
                {num}
              </button>
            ))}

            <button
              type="button"
              disabled={loading || pin.length === 0}
              onClick={onLimpar}
              className="h-18 rounded-2xl border border-rose-800/60 bg-rose-950/40 hover:bg-rose-900/50 active:scale-95 flex flex-col items-center justify-center text-xs font-bold text-rose-300 transition disabled:opacity-40"
            >
              <RotateCcw className="h-5 w-5 mb-0.5" />
              Limpar
            </button>

            <button
              type="button"
              disabled={loading || pin.length >= 6}
              onClick={() => onDigito('0')}
              className="h-18 rounded-2xl border border-slate-700/80 bg-slate-800/90 hover:bg-slate-700 active:scale-95 text-2xl font-extrabold text-white shadow transition disabled:opacity-50"
            >
              0
            </button>

            <button
              type="button"
              disabled={loading || pin.length === 0}
              onClick={onApagar}
              className="h-18 rounded-2xl border border-slate-700 bg-slate-800/60 hover:bg-slate-700 active:scale-95 flex flex-col items-center justify-center text-xs font-bold text-slate-300 transition disabled:opacity-40"
            >
              <Delete className="h-5 w-5 mb-0.5" />
              Apagar
            </button>
          </div>

          <button
            type="button"
            disabled={loading || pin.length !== 6}
            onClick={() => onConfirmar(pin)}
            className="w-full h-16 rounded-2xl bg-blue-600 hover:bg-blue-500 active:scale-[0.99] disabled:bg-slate-800 disabled:text-slate-500 text-lg font-extrabold text-white shadow-lg shadow-blue-900/40 flex items-center justify-center gap-3 transition"
          >
            {loading ? (
              <>
                <RefreshCw className="h-5 w-5 animate-spin" />
                Validando Código...
              </>
            ) : (
              <>
                Continuar para Biometria Facial
                <ArrowRight className="h-5 w-5" />
              </>
            )}
          </button>
        </div>
      </div>
    </div>
  );
};
