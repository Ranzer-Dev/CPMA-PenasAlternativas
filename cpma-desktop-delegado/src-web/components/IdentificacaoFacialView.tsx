import React, { useState, useRef, useEffect } from 'react';
import { Usuario, ReconhecimentoFacialResponse } from '../types';
import { useWebcam } from '../utils/useWebcam';
import { api, normalizarFotoBase64 } from '../services/api';
import { formatarCPF } from '../utils/formatters';
import {
  Camera,
  Upload,
  UserCheck,
  Search,
  CheckCircle,
  AlertCircle,
  ArrowRight,
} from 'lucide-react';

const PRAZO_IDENTIFICACAO_MS = 60_000;

interface IdentificacaoFacialViewProps {
  onVoltar: () => void;
  onAbrirDetalhe: (u: Usuario) => void;
}

export const IdentificacaoFacialView: React.FC<IdentificacaoFacialViewProps> = ({
  onVoltar,
  onAbrirDetalhe,
}) => {
  const [imagemAtual, setImagemAtual] = useState<string | null>(null);
  const [cameraAtiva, setCameraAtiva] = useState(false);
  const [processando, setProcessando] = useState(false);
  const [resultadoMatch, setResultadoMatch] = useState<{
    usuario: Usuario;
    similaridade: number;
  } | null>(null);
  const [erro, setErro] = useState<string | null>(null);

  const videoRef = useRef<HTMLVideoElement | null>(null);
  const webcam = useWebcam(videoRef, { width: 480, height: 480 });

  useEffect(() => {
    iniciarCamera();
  }, []);

  const iniciarCamera = async () => {
    setCameraAtiva(true);
    setErro(null);
    try {
      await webcam.ligar();
    } catch (e) {
      console.warn('Webcam não disponível:', e);
      setCameraAtiva(false);
    }
  };

  const pararCamera = () => {
    webcam.parar();
    setCameraAtiva(false);
  };

  const capturarSnapshotBase64 = (): string | null => {
    if (videoRef.current) {
      const canvas = document.createElement('canvas');
      canvas.width = 400;
      canvas.height = 400;
      const ctx = canvas.getContext('2d');
      if (ctx) {
        ctx.drawImage(videoRef.current, 0, 0, 400, 400);
        const dataUrl = canvas.toDataURL('image/jpeg', 0.85);
        setImagemAtual(dataUrl);
        setResultadoMatch(null);
        // com a foto na tela a camera nao e mais vista; "Limpar" a liga de novo
        pararCamera();
        return dataUrl;
      }
    }
    return null;
  };

  // Enquanto o servidor procura, a foto nao muda: o resultado tem de ser o da foto na tela (B89).
  const handleUploadFoto = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (file && !processando) {
      const reader = new FileReader();
      reader.onloadend = () => {
        setImagemAtual(reader.result as string);
        setResultadoMatch(null);
        pararCamera();
      };
      reader.readAsDataURL(file);
    }
  };

  const handleIdentificar = async () => {
    let fotoParaEnviar = imagemAtual;
    if (!fotoParaEnviar && cameraAtiva) {
      fotoParaEnviar = capturarSnapshotBase64();
    }

    if (!fotoParaEnviar) {
      setErro('Por favor, capture ou carregue uma imagem com rosto.');
      return;
    }

    setProcessando(true);
    setErro(null);
    setResultadoMatch(null);

    try {
      // A busca compara com todos os apenados, um por vez no servidor: 15 s nao bastam numa base grande.
      const res = await api.post<ReconhecimentoFacialResponse>(
        '/totem/reconhecer',
        { fotoCapturadaBase64: fotoParaEnviar },
        { timeoutMs: PRAZO_IDENTIFICACAO_MS },
      );

      if (res.sucesso && res.usuarioId) {
        const usuario = await api.get<Usuario>(`/usuarios/${res.usuarioId}`);
        const confPercent = res.confidence
          ? Math.round(res.confidence * 1000) / 10
          : 95.0;
        setResultadoMatch({
          usuario,
          similaridade: confPercent,
        });
      } else {
        setErro(
          res.mensagem ||
            'Nenhum apenado correspondente foi reconhecido na base biométrica.'
        );
      }
    } catch (err: any) {
      setErro(
        err?.message ||
          'Falha ao consultar o motor biométrico facial (verifique se o cpma-facial-service está ativo na porta 8001).'
      );
    } finally {
      setProcessando(false);
    }
  };

  return (
    <div className="max-w-5xl mx-auto px-4 py-8 space-y-8">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h2 className="text-2xl font-bold text-slate-900 flex items-center space-x-2">
            <Camera className="w-6 h-6 text-blue-600" />
            <span>Identificação e Biometria Facial (1:N)</span>
          </h2>
          <p className="text-xs text-slate-500 mt-1">
            Reconhecimento biométrico de apenados através de captura por webcam ou upload de fotos
          </p>
        </div>
        <button
          onClick={onVoltar}
          className="px-4 py-2 border border-slate-300 rounded-lg text-xs font-semibold text-slate-700 hover:bg-slate-50 cursor-pointer self-start sm:self-auto"
        >
          Voltar
        </button>
      </div>

      {erro && (
        <div className="p-3 bg-red-50 border border-red-200 text-red-700 text-xs rounded-xl flex items-center space-x-2">
          <AlertCircle className="w-4 h-4 shrink-0 text-red-600" />
          <span>{erro}</span>
        </div>
      )}

      <div className="grid grid-cols-1 md:grid-cols-2 gap-8 items-start">
        {/* Left: Camera view */}
        <div className="bg-white rounded-2xl p-6 border border-slate-200 shadow-sm space-y-4">
          <div className="flex items-center justify-between pb-3 border-b border-slate-100">
            <h3 className="font-bold text-slate-900 text-sm">Dispositivo de Captura</h3>
            <span className="text-2xs font-semibold px-2 py-0.5 rounded-md bg-blue-50 text-blue-700">
              {cameraAtiva ? 'Câmera Ativa' : 'Imagem Estática'}
            </span>
          </div>

          <div className="relative w-full aspect-square max-w-sm mx-auto bg-slate-900 rounded-2xl overflow-hidden flex items-center justify-center border-2 border-slate-200 shadow-inner">
            {imagemAtual ? (
              <img src={imagemAtual} alt="Foto Capturada" className="w-full h-full object-cover" />
            ) : cameraAtiva ? (
              <video ref={videoRef} className="w-full h-full object-cover" autoPlay playsInline />
            ) : (
              <div className="text-slate-400 text-center p-4 space-y-2">
                <Camera className="w-12 h-12 mx-auto text-slate-500" />
                <p className="text-xs">Nenhuma imagem carregada</p>
              </div>
            )}

            <div className="absolute inset-0 m-12 border-2 border-dashed border-emerald-400/70 rounded-2xl pointer-events-none flex items-center justify-center">
              <span className="text-3xs text-emerald-300 bg-slate-900/80 px-2 py-0.5 rounded uppercase font-bold tracking-wider">
                Detector Facial
              </span>
            </div>
          </div>

          <div className="flex flex-wrap gap-2 justify-center pt-2">
            {cameraAtiva && (
              <button
                type="button"
                onClick={capturarSnapshotBase64}
                className="px-4 py-2 bg-blue-600 hover:bg-blue-700 text-white rounded-xl text-xs font-bold transition-colors cursor-pointer"
              >
                Tirar Foto
              </button>
            )}

            <label className={`px-4 py-2 bg-slate-100 hover:bg-slate-200 text-slate-700 rounded-xl text-xs font-bold border border-slate-300 transition-colors flex items-center space-x-1 ${processando ? 'opacity-50 cursor-not-allowed' : 'cursor-pointer'}`}>
              <Upload className="w-3.5 h-3.5" />
              <span>Carregar Arquivo</span>
              <input type="file" accept="image/*" onChange={handleUploadFoto} disabled={processando} className="hidden" />
            </label>

            {imagemAtual && (
              <button
                type="button"
                disabled={processando}
                onClick={() => {
                  setImagemAtual(null);
                  setResultadoMatch(null);
                  iniciarCamera();
                }}
                className="px-3 py-2 text-xs text-slate-500 hover:text-slate-800 font-semibold cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed"
              >
                Limpar
              </button>
            )}
          </div>

          <button
            type="button"
            onClick={handleIdentificar}
            disabled={processando}
            className="w-full py-3.5 bg-emerald-600 hover:bg-emerald-700 text-white rounded-xl text-sm font-bold shadow-xs transition-colors flex items-center justify-center space-x-2 cursor-pointer disabled:opacity-50"
          >
            <UserCheck className="w-4 h-4" />
            <span>
              {processando ? 'Processando Biometria Facial...' : 'Identificar Apenado'}
            </span>
          </button>
        </div>

        {/* Right: Recognition Match Results */}
        <div className="bg-white rounded-2xl p-6 border border-slate-200 shadow-sm space-y-6">
          <div className="pb-3 border-b border-slate-100">
            <h3 className="font-bold text-slate-900 text-sm">Resultado da Análise Biométrica</h3>
            <p className="text-xs text-slate-500">Comparação real com base cadastrada de dados faciais</p>
          </div>

          {resultadoMatch ? (
            <div className="space-y-6 animate-in fade-in">
              <div className="p-4 bg-emerald-50 rounded-2xl border border-emerald-200 flex items-center justify-between">
                <div className="flex items-center space-x-2 text-emerald-800">
                  <CheckCircle className="w-5 h-5 text-emerald-600 shrink-0" />
                  <span className="font-bold text-xs">Apenado Identificado com Sucesso!</span>
                </div>
                <span className="px-2.5 py-1 bg-emerald-600 text-white rounded-full text-xs font-black">
                  {resultadoMatch.similaridade}% Confiança
                </span>
              </div>

              <div className="flex items-start space-x-4 p-4 bg-slate-50 rounded-2xl border border-slate-200">
                <div className="w-20 h-20 rounded-2xl bg-white border border-slate-300 overflow-hidden shrink-0 shadow-xs">
                  {normalizarFotoBase64(resultadoMatch.usuario.foto) ? (
                    <img
                      src={normalizarFotoBase64(resultadoMatch.usuario.foto)}
                      alt={resultadoMatch.usuario.nome}
                      className="w-full h-full object-cover"
                    />
                  ) : (
                    <div className="w-full h-full flex items-center justify-center font-bold text-slate-400">
                      {resultadoMatch.usuario.nome.charAt(0)}
                    </div>
                  )}
                </div>

                <div className="space-y-1 min-w-0">
                  <span className="text-2xs font-bold text-blue-600 uppercase bg-blue-50 px-2 py-0.5 rounded">
                    {resultadoMatch.usuario.codigo}
                  </span>
                  <h4 className="text-base font-bold text-slate-900">
                    {resultadoMatch.usuario.nome}
                  </h4>
                  <p className="text-xs text-slate-600 font-mono">
                    CPF: {formatarCPF(resultadoMatch.usuario.cpf)}
                  </p>
                  <p className="text-xs text-slate-500">
                    {resultadoMatch.usuario.cidade} - {resultadoMatch.usuario.uf}
                  </p>
                </div>
              </div>

              <div className="pt-2">
                <button
                  type="button"
                  onClick={() => onAbrirDetalhe(resultadoMatch.usuario)}
                  className="w-full py-3 bg-blue-600 hover:bg-blue-700 text-white rounded-xl text-xs font-bold shadow-xs transition-colors flex items-center justify-center space-x-2 cursor-pointer"
                >
                  <span>Abrir Ficha e Cumprimento de Pena</span>
                  <ArrowRight className="w-4 h-4" />
                </button>
              </div>
            </div>
          ) : (
            <div className="text-center py-12 text-slate-400 space-y-2">
              <Search className="w-10 h-10 mx-auto text-slate-300" />
              <p className="text-xs">
                Aponte a câmera para o rosto do apenado e clique em "Identificar Apenado".
              </p>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
