import { useState, useEffect, useCallback, useRef } from 'react';
import { TotemConfig, TotemStatusResponse } from './types';
import { getTotemConfig, initTotemConfig, totemApi } from './services/totemApi';
import { TotemKioskView } from './components/TotemKioskView';
import { ConfigServidorModal } from './components/ConfigServidorModal';
import { PinOperador } from './components/PinOperador';

/** Igual ao prazo do processo principal (electron/operador.cjs): depois dele, salvar e sair seriam recusados. */
const SESSAO_OPERADOR_MS = 5 * 60_000;

export function App() {
  const [config, setConfig] = useState<TotemConfig>(getTotemConfig());
  const [serverStatus, setServerStatus] = useState<TotemStatusResponse | null>(null);
  const [configModalOpen, setConfigModalOpen] = useState<boolean>(false);
  const [pin, setPin] = useState<'entrar' | 'definir' | null>(null);

  // Primeira abertura depois de instalar: o PIN e criado antes de qualquer apenado usar o totem.
  useEffect(() => {
    window.electronAPI?.operador.situacao().then((s) => {
      if (!s.definido) setPin('definir');
    });
  }, []);

  const abrirConfig = useCallback(() => {
    if (window.electronAPI) setPin((atual) => atual ?? 'entrar');
    else setConfigModalOpen(true); // no navegador (desenvolvimento) nao ha quiosque a proteger
  }, []);

  const fecharConfig = useCallback(() => {
    window.electronAPI?.operador.sair();
    setConfigModalOpen(false);
  }, []);

  useEffect(() => {
    if (!configModalOpen) return;
    const timer = setTimeout(fecharConfig, SESSAO_OPERADOR_MS);
    return () => clearTimeout(timer);
  }, [configModalOpen, fecharConfig]);

  const fecharPin = useCallback(() => setPin(null), []);
  const pinAceito = useCallback(() => {
    setPin(null);
    setConfigModalOpen(pin === 'entrar');
  }, [pin]);

  // Cada consulta do status (e cada configuração salva) leva um número; só a mais nova muda a tela (B74).
  const ultimaConsulta = useRef(0);
  const checkServerConnectivity = useCallback(async (overrideCfg?: TotemConfig) => {
    const esta = ++ultimaConsulta.current;
    let resp: TotemStatusResponse | null = null;
    try {
      resp = await totemApi.verificarStatusServidor(overrideCfg);
    } catch {
      resp = null;
    }
    if (esta === ultimaConsulta.current) setServerStatus(resp);
  }, []);

  useEffect(() => {
    let mounted = true;
    initTotemConfig().then((loadedCfg) => {
      if (!mounted) return;
      setConfig(loadedCfg);
      checkServerConnectivity(loadedCfg);
    });

    const interval = setInterval(() => {
      checkServerConnectivity();
    }, 15000);

    return () => {
      mounted = false;
      clearInterval(interval);
    };
  }, [checkServerConnectivity]);

  // Com teclado: Ctrl+Shift+C abre a area do operador, que pede o PIN
  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && e.shiftKey && e.key.toLowerCase() === 'c') {
        e.preventDefault();
        if (!configModalOpen) abrirConfig();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [configModalOpen, abrirConfig]);

  return (
    <>
      <TotemKioskView
        config={config}
        serverStatus={serverStatus}
        onOpenConfig={abrirConfig}
        onRefreshStatus={() => checkServerConnectivity(config)}
      />

      <ConfigServidorModal
        isOpen={configModalOpen}
        onClose={fecharConfig}
        onSaved={(newConfig, newStatus) => {
          ultimaConsulta.current++;
          setConfig(newConfig);
          setServerStatus(newStatus);
        }}
      />

      {pin && <PinOperador key={pin} modo={pin} onPronto={pinAceito} onCancelar={pin === 'entrar' ? fecharPin : undefined} />}
    </>
  );
}

export default App;
