import React, { useCallback, useEffect, useReducer, useRef, useState } from 'react';
import { Shield, Wifi, WifiOff, Settings, RefreshCw } from 'lucide-react';
import { TotemConfig, TotemStatusResponse } from '../types';
import { totemApi } from '../services/totemApi';
import { useCamera } from '../hooks/useCamera';
import {
  AcaoFluxo,
  ESTADO_INICIAL,
  fluxoTotemReducer,
  mensagemDeErro,
  MSG_FALHA_BIOMETRIA,
  MSG_FALHA_CODIGO,
  respostaDoCodigo,
  sessaoDaBiometria,
  TAMANHO_CODIGO,
  TEMPO_OCIOSO_SEGUNDOS,
} from '../fluxo/fluxoTotem';
import { EtapaPin } from './EtapaPin';
import { EtapaBiometria } from './EtapaBiometria';
import { EtapaProntuario } from './EtapaProntuario';

interface TotemKioskViewProps {
  config: TotemConfig;
  serverStatus: TotemStatusResponse | null;
  onOpenConfig: () => void;
  onRefreshStatus: () => void;
}

function alvoEditavel(alvo: EventTarget | null): boolean {
  const el = alvo as HTMLElement | null;
  if (!el || typeof el.closest !== 'function') return false;
  return ['INPUT', 'TEXTAREA', 'SELECT'].includes(el.tagName) || el.isContentEditable || !!el.closest('[role="dialog"]');
}

function acaoDaTecla(tecla: string): AcaoFluxo | null {
  if (/^[0-9]$/.test(tecla)) return { tipo: 'DIGITO', digito: tecla };
  if (tecla === 'Backspace') return { tipo: 'APAGAR' };
  if (tecla === 'Escape') return { tipo: 'LIMPAR' };
  return null;
}

export const TotemKioskView: React.FC<TotemKioskViewProps> = ({
  config,
  serverStatus,
  onOpenConfig,
  onRefreshStatus,
}) => {
  const [estado, despachar] = useReducer(fluxoTotemReducer, ESTADO_INICIAL);
  const [erroImpressao, setErroImpressao] = useState(false);
  const { etapa, pin, carregando: loading, nomeApenado, prontuario, segundosRestantes } = estado;

  const camera = useCamera(etapa === 'ETAPA_2_BIOMETRIA');
  const {
    videoRef,
    usarSidecarLocal,
    streamMjpegUrl,
    cameras: camerasWebRtc,
    selectedDeviceId,
    setSelectedDeviceId,
    pronta: cameraPronta,
  } = camera;
  const erro = estado.erro ?? camera.erro;

  const reiniciarFluxo = useCallback(() => despachar({ tipo: 'REINICIAR' }), []);
  const adicionarDigito = (digito: string) => despachar({ tipo: 'DIGITO', digito });
  const apagarDigito = () => despachar({ tipo: 'APAGAR' });
  const limparPin = () => despachar({ tipo: 'LIMPAR' });

  // Teclado numerico fisico na etapa 1 (sem roubar teclas de campos e janelas, ex.: ConfigServidorModal)
  useEffect(() => {
    if (etapa !== 'ETAPA_1_PIN') return;
    const handleKeyDown = (ev: KeyboardEvent) => {
      if (ev.ctrlKey || ev.altKey || ev.metaKey || alvoEditavel(ev.target)) return;
      const acao = acaoDaTecla(ev.key);
      if (acao) {
        ev.preventDefault();
        despachar(acao);
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [etapa]);

  // O aviso da impressao e de quem tentou imprimir: nao passa para o proximo
  useEffect(() => setErroImpressao(false), [etapa]);

  // Etapas 1 e 2 paradas (B72): toque, tecla ou mudanca do fluxo recomecam a contagem; o redutor decide se reinicia.
  const [toques, setToques] = useState(0);
  useEffect(() => {
    const tocou = () => setToques((n) => n + 1);
    window.addEventListener('pointerdown', tocou);
    window.addEventListener('keydown', tocou);
    return () => {
      window.removeEventListener('pointerdown', tocou);
      window.removeEventListener('keydown', tocou);
    };
  }, []);
  useEffect(() => {
    if (etapa === 'ETAPA_3_PRONTUARIO' || loading) return;
    const timer = setTimeout(() => despachar({ tipo: 'OCIOSO' }), TEMPO_OCIOSO_SEGUNDOS * 1000);
    return () => clearTimeout(timer);
  }, [estado, toques]);

  // Encerramento automatico da etapa 3 (privacidade): o relogio so dispara TICK
  useEffect(() => {
    if (etapa !== 'ETAPA_3_PRONTUARIO') return;
    const timer = setInterval(() => despachar({ tipo: 'TICK' }), 1000);
    return () => clearInterval(timer);
  }, [etapa]);

  const handleValidarPinEtapa1 = useCallback(
    async (codigoPin: string) => {
      if (codigoPin.length !== TAMANHO_CODIGO || loading) return;
      despachar({ tipo: 'ENVIANDO' });
      try {
        despachar(respostaDoCodigo(await totemApi.validarCodigoEtapa1(codigoPin)));
      } catch (err) {
        despachar({ tipo: 'CODIGO_RECUSADO', mensagem: mensagemDeErro(err, MSG_FALHA_CODIGO) });
      }
    },
    [loading],
  );

  // O sexto digito envia o codigo
  useEffect(() => {
    if (etapa === 'ETAPA_1_PIN' && pin.length === TAMANHO_CODIGO && !loading) {
      handleValidarPinEtapa1(pin);
    }
  }, [pin, etapa, loading, handleValidarPinEtapa1]);

  // Rosto aceito gasta o codigo. Se o prontuario nao carregar depois disso, a nova
  // tentativa so recarrega o prontuario com a mesma sessao, sem pedir outra
  // biometria (que o servidor recusaria). Fica so na memoria e some ao voltar ao inicio (B14).
  const sessaoAceita = useRef<{ usuarioId: number; tokenSessao: string } | null>(null);
  useEffect(() => {
    if (etapa === 'ETAPA_1_PIN') sessaoAceita.current = null;
  }, [etapa]);

  const handleCapturarEValidarBiometria = async () => {
    if (loading) return;
    despachar({ tipo: 'ENVIANDO' });
    try {
      if (!sessaoAceita.current) {
        const foto = await camera.capturar();
        const sessao = sessaoDaBiometria(await totemApi.validarBiometriaEtapa2(pin, foto));
        if ('recusa' in sessao) {
          despachar({ tipo: 'BIOMETRIA_RECUSADA', mensagem: sessao.recusa });
          return;
        }
        sessaoAceita.current = sessao;
      }
    } catch (err) {
      despachar({ tipo: 'BIOMETRIA_RECUSADA', mensagem: mensagemDeErro(err, MSG_FALHA_BIOMETRIA) });
      return;
    }
    const { usuarioId, tokenSessao } = sessaoAceita.current;
    try {
      const dados = await totemApi.carregarProntuarioApenado(usuarioId, tokenSessao);
      sessaoAceita.current = null;
      camera.parar();
      despachar({ tipo: 'PRONTUARIO_CARREGADO', prontuario: dados });
    } catch (err) {
      despachar({
        tipo: 'BIOMETRIA_RECUSADA',
        mensagem: `Seu rosto foi confirmado, mas o prontuário não carregou (${mensagemDeErro(err, 'falha de conexão')}). Toque no botão para tentar de novo.`,
      });
    }
  };

  const handleImprimirComprovante = async () => {
    if (window.electronAPI?.print) {
      setErroImpressao(false);
      const resposta = await window.electronAPI.print().catch(() => ({ ok: false }));
      setErroImpressao(!resposta.ok);
    } else {
      window.print();
    }
  };

  const online =
    !!serverStatus && (serverStatus.status === 'UP' || serverStatus.status === 'ONLINE');

  return (
    <div className="min-h-screen flex flex-col bg-gradient-to-b from-slate-950 via-slate-900 to-slate-950 text-slate-100">
      {/* BARRA SUPERIOR INSTITUCIONAL (OCULTA NA IMPRESSÃO) */}
      <header className="no-print border-b border-slate-800/80 bg-slate-950/90 backdrop-blur px-6 py-4 flex items-center justify-between">
        <div className="flex items-center gap-4">
          <div className="flex h-12 w-12 items-center justify-center rounded-2xl bg-blue-600/20 border border-blue-500/40 text-blue-400 shadow-inner">
            <Shield className="h-7 w-7" />
          </div>
          <div>
            <div className="flex items-center gap-2">
              <span className="text-xs font-bold uppercase tracking-widest text-blue-400">
                Governo do Estado de São Paulo • SAP / CPMA
              </span>
            </div>
            <h1 className="text-xl font-extrabold tracking-tight text-white">
              Terminal de Autoatendimento e Consulta do Apenado
            </h1>
          </div>
        </div>

        {/* Conexão com o servidor; o botão abre a área do operador, que pede PIN */}
        <div className="flex items-center gap-3">
          <button
            type="button"
            onClick={onRefreshStatus}
            title="Atualizar status da conexão"
            className="rounded-xl border border-slate-800 bg-slate-900 p-2.5 text-slate-400 hover:bg-slate-800 hover:text-white transition"
          >
            <RefreshCw className="h-4 w-4" />
          </button>

          <button
            type="button"
            onClick={onOpenConfig}
            className={`flex items-center gap-2.5 rounded-xl border px-4 py-2 text-xs font-semibold transition ${
              online
                ? 'border-emerald-500/40 bg-emerald-950/40 text-emerald-300 hover:bg-emerald-900/50'
                : 'border-rose-500/50 bg-rose-950/50 text-rose-300 hover:bg-rose-900/60 animate-pulse'
            }`}
          >
            {online ? (
              <Wifi className="h-4 w-4 text-emerald-400" />
            ) : (
              <WifiOff className="h-4 w-4 text-rose-400" />
            )}
            <div className="text-left">
              <div className="font-bold">
                {online ? 'Conectado ao PC do Delegado' : 'Sem Conexão com Servidor'}
              </div>
              <div className="text-[11px] opacity-80 font-mono">
                {config.serverIp}:{config.serverPort}
              </div>
            </div>
            <Settings className="h-4 w-4 ml-1 opacity-75" />
          </button>
        </div>
      </header>

      {/* INDICADOR DE ETAPAS (STEPPER) */}
      <div className="no-print border-b border-slate-800/60 bg-slate-900/40 px-6 py-3">
        <div className="max-w-4xl mx-auto flex items-center justify-between">
          <div
            className={`flex items-center gap-2.5 text-sm font-bold ${
              etapa === 'ETAPA_1_PIN' ? 'text-blue-400' : 'text-emerald-400'
            }`}
          >
            <span
              className={`flex h-7 w-7 items-center justify-center rounded-full text-xs font-extrabold ${
                etapa === 'ETAPA_1_PIN'
                  ? 'bg-blue-600 text-white ring-4 ring-blue-500/20'
                  : 'bg-emerald-600 text-white'
              }`}
            >
              1
            </span>
            <span>Código de Acesso (PIN)</span>
          </div>

          <div className="h-0.5 flex-1 mx-4 bg-slate-800" />

          <div
            className={`flex items-center gap-2.5 text-sm font-bold ${
              etapa === 'ETAPA_2_BIOMETRIA'
                ? 'text-blue-400'
                : etapa === 'ETAPA_3_PRONTUARIO'
                ? 'text-emerald-400'
                : 'text-slate-500'
            }`}
          >
            <span
              className={`flex h-7 w-7 items-center justify-center rounded-full text-xs font-extrabold ${
                etapa === 'ETAPA_2_BIOMETRIA'
                  ? 'bg-blue-600 text-white ring-4 ring-blue-500/20'
                  : etapa === 'ETAPA_3_PRONTUARIO'
                  ? 'bg-emerald-600 text-white'
                  : 'bg-slate-800 text-slate-400'
              }`}
            >
              2
            </span>
            <span>Reconhecimento Facial</span>
          </div>

          <div className="h-0.5 flex-1 mx-4 bg-slate-800" />

          <div
            className={`flex items-center gap-2.5 text-sm font-bold ${
              etapa === 'ETAPA_3_PRONTUARIO' ? 'text-emerald-400' : 'text-slate-500'
            }`}
          >
            <span
              className={`flex h-7 w-7 items-center justify-center rounded-full text-xs font-extrabold ${
                etapa === 'ETAPA_3_PRONTUARIO'
                  ? 'bg-emerald-600 text-white ring-4 ring-emerald-500/20'
                  : 'bg-slate-800 text-slate-400'
              }`}
            >
              3
            </span>
            <span>Prontuário e Horas Cumpridas</span>
          </div>
        </div>
      </div>

      {/* CONTEÚDO PRINCIPAL */}
      <main className="flex-1 flex flex-col justify-center p-6 max-w-6xl w-full mx-auto">
        {etapa === 'ETAPA_1_PIN' && (
          <EtapaPin
            pin={pin}
            loading={loading}
            erro={erro}
            online={online}
            config={config}
            onOpenConfig={onOpenConfig}
            onDigito={adicionarDigito}
            onApagar={apagarDigito}
            onLimpar={limparPin}
            onConfirmar={handleValidarPinEtapa1}
          />
        )}

        {etapa === 'ETAPA_2_BIOMETRIA' && (
          <EtapaBiometria
            loading={loading}
            erro={erro}
            nomeApenado={nomeApenado}
            videoRef={videoRef}
            usarSidecarLocal={usarSidecarLocal}
            streamMjpegUrl={streamMjpegUrl}
            camerasWebRtc={camerasWebRtc}
            selectedDeviceId={selectedDeviceId}
            setSelectedDeviceId={setSelectedDeviceId}
            cameraPronta={cameraPronta}
            onCancelar={reiniciarFluxo}
            onCapturar={handleCapturarEValidarBiometria}
          />
        )}

        {erroImpressao && (
          <p role="alert" className="no-print mb-4 rounded-2xl border border-amber-500/40 bg-amber-950/40 p-4 text-sm font-semibold text-amber-200">
            Não foi possível imprimir. Peça ajuda no balcão de atendimento.
          </p>
        )}

        {etapa === 'ETAPA_3_PRONTUARIO' && prontuario && (
          <EtapaProntuario
            prontuario={prontuario}
            segundosRestantes={segundosRestantes}
            onMaisTempo={() => despachar({ tipo: 'MAIS_TEMPO' })}
            onImprimir={handleImprimirComprovante}
            onFinalizar={reiniciarFluxo}
          />
        )}
      </main>

      {/* RODAPÉ DO TOTEM */}
      <footer className="no-print border-t border-slate-900 bg-slate-950 px-6 py-3 flex items-center justify-between text-xs text-slate-500">
        <span>
          CPMA Totem • Terminal ID: <strong className="text-slate-400">{config.terminalId}</strong>
        </span>
      </footer>
    </div>
  );
};
