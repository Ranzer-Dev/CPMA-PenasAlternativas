import React from 'react';
import { Camera, AlertTriangle, UserCheck, RefreshCw, Sparkles } from 'lucide-react';

export interface EtapaBiometriaProps {
  loading: boolean;
  erro: string | null;
  nomeApenado: string | null;
  videoRef: React.RefObject<HTMLVideoElement | null>;
  usarSidecarLocal: boolean;
  streamMjpegUrl: string;
  camerasWebRtc: MediaDeviceInfo[];
  selectedDeviceId: string;
  setSelectedDeviceId: (id: string) => void;
  cameraPronta: boolean;
  onCancelar: () => void;
  onCapturar: () => void;
}

export const EtapaBiometria: React.FC<EtapaBiometriaProps> = ({ loading, erro, nomeApenado, videoRef, usarSidecarLocal, streamMjpegUrl, camerasWebRtc, selectedDeviceId, setSelectedDeviceId, cameraPronta, onCancelar, onCapturar }) => {
  return (
    <div className="max-w-4xl mx-auto w-full space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-blue-500/30 bg-blue-950/30 px-6 py-4">
        <div className="flex items-center gap-4">
          <div className="flex h-12 w-12 items-center justify-center rounded-2xl bg-blue-600 text-white">
            <UserCheck className="h-6 w-6" />
          </div>
          <div>
            <span className="text-xs font-bold uppercase tracking-wider text-blue-300">
              Código Validado • Etapa 2 de 3
            </span>
            <h2 className="text-2xl font-extrabold text-white">
              Olá, {nomeApenado || 'Prestador'}
            </h2>
          </div>
        </div>

        <button
          type="button"
          disabled={loading}
          onClick={onCancelar}
          className="rounded-xl border border-slate-700 bg-slate-800/80 px-4 py-2.5 text-xs font-bold text-slate-300 hover:bg-slate-700 transition"
        >
          Cancelar / Voltar ao Início
        </button>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-12 gap-6 items-center">
        {/* Visor da Câmera */}
        <div className="md:col-span-7">
          <div className="relative aspect-[4/3] w-full overflow-hidden rounded-3xl border-2 border-blue-500/50 bg-slate-950 shadow-2xl">
            {usarSidecarLocal ? (
              <img
                src={streamMjpegUrl}
                alt="Stream Biométrico"
                className="h-full w-full object-cover"
              />
            ) : (
              <video
                ref={videoRef}
                autoPlay
                playsInline
                muted
                className="h-full w-full object-cover -scale-x-100"
              />
            )}

            {/* Guia oval de enquadramento facial */}
            <div className="pointer-events-none absolute inset-0 flex items-center justify-center">
              <div className="h-64 w-52 rounded-full border-2 border-dashed border-emerald-400/80 shadow-[0_0_0_9999px_rgba(2,6,23,0.45)]" />
            </div>

            <div className="absolute bottom-3 left-3 right-3 flex items-center justify-between rounded-xl bg-slate-950/80 backdrop-blur px-3.5 py-2 text-xs text-slate-300">
              <span className="flex items-center gap-2 font-semibold">
                <span className="h-2.5 w-2.5 rounded-full bg-emerald-400 animate-ping" />
                Posicione seu rosto no centro da marcação
              </span>
              <span className="font-mono text-[11px] text-slate-400">
                {usarSidecarLocal ? 'Sidecar 8001' : 'Câmera Local'}
              </span>
            </div>
          </div>

          {/* Seletor de câmera caso haja mais de uma */}
          {!usarSidecarLocal && camerasWebRtc.length > 1 && (
            <div className="mt-3 flex items-center gap-2">
              <span className="text-xs text-slate-400">Câmera:</span>
              <select
                value={selectedDeviceId}
                onChange={(e) => setSelectedDeviceId(e.target.value)}
                className="rounded-lg border border-slate-700 bg-slate-900 px-3 py-1.5 text-xs text-slate-200"
              >
                {camerasWebRtc.map((cam, idx) => (
                  <option key={cam.deviceId} value={cam.deviceId}>
                    {cam.label || `Câmera ${idx + 1}`}
                  </option>
                ))}
              </select>
            </div>
          )}
        </div>

        {/* Painel de Ação Biométrica */}
        <div className="md:col-span-5 space-y-5">
          <div className="rounded-3xl border border-slate-800 bg-slate-900/80 p-6 space-y-4">
            <div className="flex h-12 w-12 items-center justify-center rounded-2xl bg-emerald-500/15 border border-emerald-500/30 text-emerald-400">
              <Camera className="h-6 w-6" />
            </div>
            <h3 className="text-xl font-extrabold text-white">
              Confirmação de Identidade Facial
            </h3>
            <p className="text-sm text-slate-300 leading-relaxed">
              Para proteger seus dados pessoais (LGPD), olhe diretamente para a câmera sem
              boné ou óculos escuros e toque no botão abaixo.
            </p>

            {erro && (
              <div className="rounded-xl border border-rose-500/40 bg-rose-950/50 p-3.5 text-xs text-rose-200 flex items-start gap-2.5">
                <AlertTriangle className="h-4 w-4 text-rose-400 shrink-0 mt-0.5" />
                <span>{erro}</span>
              </div>
            )}

            <button
              type="button"
              disabled={loading || !cameraPronta}
              onClick={onCapturar}
              className="w-full h-16 rounded-2xl bg-emerald-600 hover:bg-emerald-500 active:scale-[0.99] disabled:bg-slate-800 disabled:text-slate-500 text-lg font-extrabold text-white shadow-lg shadow-emerald-900/40 flex items-center justify-center gap-3 transition"
            >
              {loading ? (
                <>
                  <RefreshCw className="h-5 w-5 animate-spin" />
                  Verificando Biometria...
                </>
              ) : (
                <>
                  <Sparkles className="h-5 w-5" />
                  Capturar e Consultar Prontuário
                </>
              )}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
