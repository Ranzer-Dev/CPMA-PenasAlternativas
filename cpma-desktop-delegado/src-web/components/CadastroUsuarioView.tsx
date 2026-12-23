import React, { useState, useEffect, useRef } from 'react';
import { Usuario } from '../types';
import { useWebcam } from '../utils/useWebcam';
import { reduzirFoto } from '../utils/reduzirFoto';
import { api, ApiError, normalizarFotoBase64 } from '../services/api';
import { formatarCPF, formatarTelefone, formatarCEP } from '../utils/formatters';
import {
  Users,
  Edit,
  Trash2,
  Camera,
  Upload,
  Check,
  AlertCircle,
  Search,
} from 'lucide-react';
import {
  CIDADE_PADRAO, NACIONALIDADE_PADRAO, UF_PADRAO, payloadDoUsuario, proximoCodigoApenado, recusaDoUsuario,
} from '../cadastros/formularios';
import { buscarApenados } from '../utils/busca';

interface CadastroUsuarioViewProps {
  adminId: number;
  usuarioParaEditar?: Usuario | null;
  onVoltar: () => void;
  onSalvo: () => void;
}

export const CadastroUsuarioView: React.FC<CadastroUsuarioViewProps> = ({
  adminId,
  usuarioParaEditar,
  onVoltar,
  onSalvo,
}) => {
  const [usuarios, setUsuarios] = useState<Usuario[]>([]);
  const [filtro, setFiltro] = useState('');

  // Form State
  const [idUsuario, setIdUsuario] = useState<number | undefined>(usuarioParaEditar?.idUsuario);
  const [codigo, setCodigo] = useState(usuarioParaEditar?.codigo || 'PENA-001');
  const [nome, setNome] = useState(usuarioParaEditar?.nome || '');
  const [cpf, setCpf] = useState(usuarioParaEditar?.cpf ? formatarCPF(usuarioParaEditar.cpf) : '');
  const [dataNascimento, setDataNascimento] = useState(usuarioParaEditar?.dataNascimento || '');
  const [telefone, setTelefone] = useState(
    usuarioParaEditar?.telefone ? formatarTelefone(usuarioParaEditar.telefone) : ''
  );
  const [endereco, setEndereco] = useState(usuarioParaEditar?.endereco || '');
  const [bairro, setBairro] = useState(usuarioParaEditar?.bairro || '');
  // O padrao so vale para cadastro novo; na edicao, vazio continua vazio (B87).
  const [cidade, setCidade] = useState(usuarioParaEditar ? usuarioParaEditar.cidade || '' : CIDADE_PADRAO);
  const [uf, setUf] = useState(usuarioParaEditar ? usuarioParaEditar.uf || '' : UF_PADRAO);
  const [cep, setCep] = useState(usuarioParaEditar?.cep ? formatarCEP(usuarioParaEditar.cep) : '');
  const [nacionalidade, setNacionalidade] = useState(
    usuarioParaEditar ? usuarioParaEditar.nacionalidade || '' : NACIONALIDADE_PADRAO
  );
  const [observacao, setObservacao] = useState(usuarioParaEditar?.observacao || '');
  const [foto, setFoto] = useState(usuarioParaEditar?.foto || '');
  const [fotoRemovida, setFotoRemovida] = useState(false);
  // A versao que o formulario mostra; vai na edicao e troca pela nova depois de salvar (B59).
  const [versao, setVersao] = useState<number | undefined>(usuarioParaEditar?.versao);

  // Webcam Capture State
  const [cameraAtiva, setCameraAtiva] = useState(false);
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const webcam = useWebcam(videoRef, { width: 400, height: 400 });

  const [erro, setErro] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [sucesso, setSucesso] = useState<string | null>(null);
  // A foto foi salva sem o servico facial conferir se ha rosto (B46).
  const [avisoFoto, setAvisoFoto] = useState<string | null>(null);
  const [salvando, setSalvando] = useState(false);

  // Devolve a lista recem-carregada: quem limpa o formulario logo depois sugere o codigo por ela,
  // e nao pelo estado da renderizacao anterior (B81). Null se a carga falhou.
  const carregarUsuarios = async (): Promise<Usuario[] | null> => {
    try {
      const data = (await api.get<Usuario[]>('/usuarios')) || [];
      setUsuarios(data);
      if (!idUsuario) {
        setCodigo(proximoCodigoApenado(data.length));
      }
      return data;
    } catch (e: any) {
      setErro(e?.message || 'Erro ao carregar lista de apenados.');
      return null;
    }
  };

  useEffect(() => {
    carregarUsuarios();
  }, []);

  // A lista nao traz a foto (B45): ao abrir para edicao, a foto vem de GET /usuarios/{id}.
  // So entra se o delegado ainda estiver no mesmo apenado e nao tiver mexido na foto.
  const edicaoAtual = useRef<number | undefined>(undefined);
  const fotoMexida = useRef(false);
  const mudarFoto = (nova: string, removida = false) => {
    fotoMexida.current = true;
    setFoto(nova);
    setFotoRemovida(removida);
  };

  const preencherParaEdicao = (u: Usuario) => {
    edicaoAtual.current = u.idUsuario;
    fotoMexida.current = false;
    setIdUsuario(u.idUsuario);
    setVersao(u.versao);
    setCodigo(u.codigo);
    setNome(u.nome);
    setCpf(formatarCPF(u.cpf));
    setDataNascimento(u.dataNascimento || '');
    setTelefone(formatarTelefone(u.telefone || ''));
    setEndereco(u.endereco || '');
    setBairro(u.bairro || '');
    setCidade(u.cidade || '');
    setUf(u.uf || '');
    setCep(formatarCEP(u.cep || ''));
    setNacionalidade(u.nacionalidade || '');
    setObservacao(u.observacao || '');
    setFoto(u.foto || '');
    setFotoRemovida(false);
    setFieldErrors({});
    setErro(null);
    if (!u.foto) {
      api
        .get<Usuario>(`/usuarios/${u.idUsuario}`)
        .then((completo) => {
          if (edicaoAtual.current === u.idUsuario && !fotoMexida.current && completo?.foto) {
            setFoto(completo.foto);
          }
        })
        .catch(() => {});
    }
  };

  useEffect(() => {
    if (usuarioParaEditar) {
      preencherParaEdicao(usuarioParaEditar);
    }
  }, [usuarioParaEditar]);

  const limparFormulario = (cadastrados: number = usuarios.length) => {
    edicaoAtual.current = undefined;
    setIdUsuario(undefined);
    setVersao(undefined);
    setCodigo(proximoCodigoApenado(cadastrados));
    setNome('');
    setCpf('');
    setDataNascimento('');
    setTelefone('');
    setEndereco('');
    setBairro('');
    setCidade(CIDADE_PADRAO);
    setUf(UF_PADRAO);
    setCep('');
    setNacionalidade(NACIONALIDADE_PADRAO);
    setObservacao('');
    setFoto('');
    setFotoRemovida(false);
    setFieldErrors({});
    setErro(null);
    setSucesso(null);
    setAvisoFoto(null);
  };

  const iniciarCamera = async () => {
    setCameraAtiva(true);
    try {
      await webcam.ligar();
    } catch (err) {
      console.warn('Câmera indisponível:', err);
      setErro('Não foi possível acessar a câmera do dispositivo.');
      setCameraAtiva(false);
    }
  };

  const capturarFoto = () => {
    if (videoRef.current) {
      const canvas = document.createElement('canvas');
      canvas.width = 400;
      canvas.height = 400;
      const ctx = canvas.getContext('2d');
      if (ctx) {
        ctx.drawImage(videoRef.current, 0, 0, 400, 400);
        const dataUrl = canvas.toDataURL('image/jpeg', 0.85);
        mudarFoto(dataUrl);
      }
      pararCamera();
    }
  };

  const pararCamera = () => {
    webcam.parar();
    setCameraAtiva(false);
  };

  const handleUploadFoto = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (file) {
      const reader = new FileReader();
      reader.onloadend = () => {
        reduzirFoto(reader.result as string).then((reduzida) => mudarFoto(reduzida));
      };
      reader.readAsDataURL(file);
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErro(null);
    setFieldErrors({});
    setSucesso(null);
    setAvisoFoto(null);

    const recusa = recusaDoUsuario({ nome, cpf });
    if (recusa) {
      setErro(recusa.erro);
      setFieldErrors(recusa.campos);
      return;
    }

    setSalvando(true);
    try {
      // Na edicao, foto que o delegado nao mexeu nao vai: o servidor mantem a gravada.
      const fotoParaEnviar = idUsuario && !fotoMexida.current ? '' : foto;
      const payload = payloadDoUsuario(
        { codigo, nome, cpf, dataNascimento, telefone, endereco, bairro, cidade, uf, cep, nacionalidade, observacao, foto: fotoParaEnviar, fotoRemovida, versao },
        usuarios.length,
        adminId,
      );

      const salvo = idUsuario
        ? await api.put<Usuario>(`/usuarios/${idUsuario}`, payload)
        : await api.post<Usuario>('/usuarios', payload);

      const lista = await carregarUsuarios();
      // Limpar apaga as mensagens: limpa primeiro e mostra depois (B83).
      if (idUsuario) {
        setVersao(salvo?.versao);
      } else {
        limparFormulario(lista?.length);
      }
      setSucesso(
        idUsuario ? 'Apenado atualizado com sucesso!' : 'Apenado cadastrado com sucesso!'
      );
      setAvisoFoto(salvo?.avisoFoto ?? null);
      onSalvo();
    } catch (err: any) {
      if (err instanceof ApiError && err.fieldErrors) {
        setFieldErrors(err.fieldErrors);
      }
      setErro(err?.message || 'Falha ao salvar dados do apenado.');
    } finally {
      setSalvando(false);
    }
  };

  const handleExcluir = async (id: number) => {
    if (!confirm('Excluir este apenado, com as penas e os códigos de acesso dele? Não dá para desfazer. Quem já tem horas lançadas não pode ser excluído.')) return;
    setErro(null);
    setSucesso(null);
    try {
      await api.delete(`/usuarios/${id}`);
      const lista = await carregarUsuarios();
      if (idUsuario === id) limparFormulario(lista?.length);
      setSucesso('Apenado excluído com sucesso.');
    } catch (err: any) {
      setErro(err?.message || 'Erro ao excluir apenado.');
    }
  };

  // Mesma busca do topo do painel: um nome nao casa com todo CPF (B82).
  const usuariosFiltrados = filtro.trim() ? buscarApenados(usuarios, filtro) : usuarios;

  const fotoPreview = normalizarFotoBase64(foto);

  return (
    <div className="max-w-6xl mx-auto px-4 py-8 space-y-8">
      {/* Top Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h2 className="text-2xl font-bold text-slate-900 flex items-center space-x-2">
            <Users className="w-6 h-6 text-blue-600" />
            <span>{idUsuario ? 'Editar Cadastro do Apenado' : 'Cadastro de Apenado'}</span>
          </h2>
          <p className="text-xs text-slate-500 mt-1">
            Gestão cadastral, biometria facial e controle de execução penal
          </p>
        </div>
        <button
          onClick={onVoltar}
          className="px-4 py-2 border border-slate-300 rounded-lg text-xs font-semibold text-slate-700 hover:bg-slate-50 cursor-pointer self-start sm:self-auto"
        >
          Voltar
        </button>
      </div>

      {/* Main Grid: Form + List */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-8">
        {/* Left: Form (7 cols) */}
        <div className="lg:col-span-7 bg-white rounded-2xl p-6 sm:p-8 border border-slate-200 shadow-sm">
          <div className="flex items-center justify-between pb-4 border-b border-slate-100 mb-6">
            <h3 className="font-bold text-slate-900 text-sm">Dados Pessoais e Cadastrais</h3>
            {idUsuario && (
              <button
                onClick={() => limparFormulario()}
                className="text-xs font-semibold text-blue-600 hover:underline cursor-pointer"
              >
                + Novo Cadastro
              </button>
            )}
          </div>

          {erro && (
            <div className="mb-4 p-3 bg-red-50 border border-red-200 text-red-700 text-xs rounded-lg flex items-center space-x-2">
              <AlertCircle className="w-4 h-4 shrink-0 text-red-600" />
              <span>{erro}</span>
            </div>
          )}

          {avisoFoto && (
            <div className="mb-4 p-3 bg-amber-50 border border-amber-200 text-amber-800 text-xs rounded-lg flex items-center space-x-2">
              <AlertCircle className="w-4 h-4 shrink-0 text-amber-600" />
              <span>{avisoFoto}</span>
            </div>
          )}
          {sucesso && (
            <div className="mb-4 p-3 bg-emerald-50 border border-emerald-200 text-emerald-700 text-xs rounded-lg flex items-center space-x-2">
              <Check className="w-4 h-4 shrink-0 text-emerald-600" />
              <span>{sucesso}</span>
            </div>
          )}

          <form onSubmit={handleSubmit} className="space-y-4">
            {/* Foto e Código */}
            <div className="flex flex-col sm:flex-row items-center gap-6 p-4 bg-slate-50 rounded-xl border border-slate-200">
              <div className="relative w-28 h-28 rounded-2xl bg-white border-2 border-slate-200 overflow-hidden shrink-0 flex items-center justify-center shadow-xs">
                {cameraAtiva ? (
                  <video ref={videoRef} className="w-full h-full object-cover" autoPlay playsInline />
                ) : fotoPreview ? (
                  <img src={fotoPreview} alt="Foto do Apenado" className="w-full h-full object-cover" />
                ) : (
                  <Users className="w-12 h-12 text-slate-300" />
                )}
              </div>

              <div className="space-y-2 flex-1 w-full text-center sm:text-left">
                <span className="text-xs font-bold text-slate-700 uppercase block">
                  Fotografia / Biometria Facial
                </span>
                <p className="text-2xs text-slate-500">
                  A foto cadastrada aqui é utilizada na validação biométrica do Totem (Etapa 2).
                </p>
                <div className="flex flex-wrap gap-2 justify-center sm:justify-start">
                  {cameraAtiva ? (
                    <>
                      <button
                        type="button"
                        onClick={capturarFoto}
                        className="px-3 py-1.5 bg-emerald-600 text-white rounded-lg text-xs font-bold hover:bg-emerald-700 cursor-pointer"
                      >
                        Capturar
                      </button>
                      <button
                        type="button"
                        onClick={pararCamera}
                        className="px-3 py-1.5 bg-slate-200 text-slate-700 rounded-lg text-xs font-bold hover:bg-slate-300 cursor-pointer"
                      >
                        Cancelar
                      </button>
                    </>
                  ) : (
                    <>
                      <button
                        type="button"
                        onClick={iniciarCamera}
                        className="flex items-center space-x-1 px-3 py-1.5 bg-blue-600 text-white rounded-lg text-xs font-bold hover:bg-blue-700 cursor-pointer"
                      >
                        <Camera className="w-3.5 h-3.5" />
                        <span>Webcam</span>
                      </button>
                      <label className="flex items-center space-x-1 px-3 py-1.5 bg-white border border-slate-300 text-slate-700 rounded-lg text-xs font-bold hover:bg-slate-50 cursor-pointer">
                        <Upload className="w-3.5 h-3.5" />
                        <span>Carregar</span>
                        <input
                          type="file"
                          accept="image/*"
                          onChange={handleUploadFoto}
                          className="hidden"
                        />
                      </label>
                      {foto && (
                        <button
                          type="button"
                          onClick={() => mudarFoto('', true)}
                          className="px-2 py-1.5 text-xs text-red-600 hover:underline cursor-pointer"
                        >
                          Remover
                        </button>
                      )}
                    </>
                  )}
                </div>
              </div>

              <div className="w-full sm:w-auto">
                <label className="text-2xs font-bold text-slate-500 uppercase block">Código</label>
                <input
                  type="text"
                  value={codigo}
                  onChange={(e) => setCodigo(e.target.value)}
                  className={`px-3 py-1.5 border rounded-lg text-xs font-mono font-bold bg-white text-blue-700 w-full sm:w-28 text-center ${
                    fieldErrors.codigo ? 'border-red-500 ring-1 ring-red-500' : 'border-slate-300'
                  }`}
                />
              </div>
            </div>

            {/* Nome Completo */}
            <div>
              <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                Nome Completo *
              </label>
              <input
                type="text"
                value={nome}
                onChange={(e) => setNome(e.target.value)}
                placeholder="Ex: João Pedro de Almeida"
                className={`w-full px-3.5 py-2.5 border rounded-lg text-sm focus:ring-2 focus:ring-blue-500 focus:outline-hidden ${
                  fieldErrors.nome ? 'border-red-500 bg-red-50/30' : 'border-slate-300'
                }`}
                required
              />
              {fieldErrors.nome && (
                <p className="text-2xs text-red-600 mt-1">{fieldErrors.nome}</p>
              )}
            </div>

            {/* CPF, Data Nasc, Telefone */}
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              <div>
                <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                  CPF *
                </label>
                <input
                  type="text"
                  value={cpf}
                  onChange={(e) => setCpf(formatarCPF(e.target.value))}
                  placeholder="000.000.000-00"
                  maxLength={14}
                  className={`w-full px-3.5 py-2.5 border rounded-lg text-sm font-mono focus:ring-2 focus:ring-blue-500 focus:outline-hidden ${
                    fieldErrors.cpf ? 'border-red-500 bg-red-50/30' : 'border-slate-300'
                  }`}
                  required
                />
                {fieldErrors.cpf && (
                  <p className="text-2xs text-red-600 mt-1">{fieldErrors.cpf}</p>
                )}
              </div>
              <div>
                <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                  Data de Nascimento
                </label>
                <input
                  type="date"
                  value={dataNascimento}
                  onChange={(e) => setDataNascimento(e.target.value)}
                  className="w-full px-3.5 py-2.5 border border-slate-300 rounded-lg text-sm focus:ring-2 focus:ring-blue-500 focus:outline-hidden"
                />
              </div>
              <div>
                <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                  Telefone
                </label>
                <input
                  type="text"
                  value={telefone}
                  onChange={(e) => setTelefone(formatarTelefone(e.target.value))}
                  placeholder="(15) 90000-0000"
                  maxLength={15}
                  className="w-full px-3.5 py-2.5 border border-slate-300 rounded-lg text-sm focus:ring-2 focus:ring-blue-500 focus:outline-hidden"
                />
              </div>
            </div>

            {/* Endereço e Bairro */}
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              <div className="sm:col-span-2">
                <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                  Endereço Residencial
                </label>
                <input
                  type="text"
                  value={endereco}
                  onChange={(e) => setEndereco(e.target.value)}
                  placeholder="Rua, número, complemento"
                  className="w-full px-3.5 py-2.5 border border-slate-300 rounded-lg text-sm focus:ring-2 focus:ring-blue-500 focus:outline-hidden"
                />
              </div>
              <div>
                <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                  Bairro
                </label>
                <input
                  type="text"
                  value={bairro}
                  onChange={(e) => setBairro(e.target.value)}
                  placeholder="Bairro"
                  className="w-full px-3.5 py-2.5 border border-slate-300 rounded-lg text-sm focus:ring-2 focus:ring-blue-500 focus:outline-hidden"
                />
              </div>
            </div>

            {/* Cidade, UF, CEP */}
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              <div>
                <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                  Cidade
                </label>
                <input
                  type="text"
                  value={cidade}
                  onChange={(e) => setCidade(e.target.value)}
                  placeholder="Votorantim"
                  className="w-full px-3.5 py-2.5 border border-slate-300 rounded-lg text-sm focus:ring-2 focus:ring-blue-500 focus:outline-hidden"
                />
              </div>
              <div>
                <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                  UF
                </label>
                <input
                  type="text"
                  value={uf}
                  maxLength={2}
                  onChange={(e) => setUf(e.target.value.toUpperCase())}
                  placeholder="SP"
                  className="w-full px-3.5 py-2.5 border border-slate-300 rounded-lg text-sm uppercase text-center focus:ring-2 focus:ring-blue-500 focus:outline-hidden"
                />
              </div>
              <div>
                <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                  CEP
                </label>
                <input
                  type="text"
                  value={cep}
                  onChange={(e) => setCep(formatarCEP(e.target.value))}
                  placeholder="18110-000"
                  maxLength={9}
                  className="w-full px-3.5 py-2.5 border border-slate-300 rounded-lg text-sm focus:ring-2 focus:ring-blue-500 focus:outline-hidden"
                />
              </div>
            </div>

            {/* Observações */}
            <div>
              <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                Observações
              </label>
              <textarea
                value={observacao}
                onChange={(e) => setObservacao(e.target.value)}
                rows={2}
                placeholder="Observações do processo penal, restrições ou aptidões profissionais..."
                className="w-full px-3.5 py-2 border border-slate-300 rounded-lg text-xs focus:ring-2 focus:ring-blue-500 focus:outline-hidden"
              />
            </div>

            {/* Submit buttons */}
            <div className="flex items-center justify-end space-x-3 pt-2">
              <button
                type="button"
                onClick={() => limparFormulario()}
                className="px-4 py-2.5 border border-slate-300 rounded-xl text-xs font-semibold text-slate-600 hover:bg-slate-50 cursor-pointer"
              >
                Limpar
              </button>
              <button
                type="submit"
                disabled={salvando}
                className="px-6 py-2.5 bg-blue-600 hover:bg-blue-700 text-white rounded-xl text-xs font-bold shadow-xs transition-colors cursor-pointer disabled:opacity-50"
              >
                {salvando ? 'Salvando...' : idUsuario ? 'Salvar Alterações' : 'Cadastrar Apenado'}
              </button>
            </div>
          </form>
        </div>

        {/* Right: Registered Apenados List (5 cols) */}
        <div className="lg:col-span-5 bg-white rounded-2xl p-6 border border-slate-200 shadow-sm space-y-4">
          <div className="flex items-center justify-between pb-3 border-b border-slate-100">
            <h3 className="font-bold text-slate-900 text-sm">Apenados Cadastrados</h3>
            <span className="text-xs font-semibold px-2 py-0.5 rounded-full bg-blue-50 text-blue-700">
              {usuarios.length}
            </span>
          </div>

          <div className="relative">
            <Search className="w-4 h-4 text-slate-400 absolute left-3 top-2.5" />
            <input
              type="text"
              value={filtro}
              onChange={(e) => setFiltro(e.target.value)}
              placeholder="Filtrar por nome, código ou CPF..."
              className="w-full pl-9 pr-3 py-2 bg-slate-50 border border-slate-200 rounded-lg text-xs focus:outline-hidden focus:bg-white focus:ring-2 focus:ring-blue-500"
            />
          </div>

          <div className="space-y-2 max-h-[500px] overflow-y-auto pr-1">
            {usuariosFiltrados.map((u) => {
              const fotoItem = normalizarFotoBase64(u.foto);
              return (
                <div
                  key={u.idUsuario}
                  className={`p-3 rounded-xl border transition-all flex items-center justify-between ${
                    idUsuario === u.idUsuario
                      ? 'border-blue-500 bg-blue-50/50'
                      : 'border-slate-200 hover:border-slate-300 bg-white'
                  }`}
                >
                  <div className="flex items-center space-x-3 min-w-0">
                    <div className="w-9 h-9 rounded-full bg-slate-200 shrink-0 overflow-hidden">
                      {fotoItem ? (
                        <img src={fotoItem} alt={u.nome} className="w-full h-full object-cover" />
                      ) : (
                        <div className="w-full h-full flex items-center justify-center text-slate-600 text-xs font-bold">
                          {u.nome.charAt(0)}
                        </div>
                      )}
                    </div>
                    <div className="min-w-0">
                      <p className="text-xs font-bold text-slate-900 truncate">{u.nome}</p>
                      <p className="text-2xs text-slate-500 font-mono">
                        {formatarCPF(u.cpf)} • {u.codigo}
                      </p>
                    </div>
                  </div>

                  <div className="flex items-center space-x-1 shrink-0 ml-2">
                    <button
                      onClick={() => preencherParaEdicao(u)}
                      title="Editar"
                      className="p-1.5 text-slate-600 hover:text-blue-600 hover:bg-slate-100 rounded-lg cursor-pointer"
                    >
                      <Edit className="w-3.5 h-3.5" />
                    </button>
                    <button
                      onClick={() => handleExcluir(u.idUsuario)}
                      title="Excluir"
                      className="p-1.5 text-slate-400 hover:text-red-600 hover:bg-red-50 rounded-lg cursor-pointer"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </div>
                </div>
              );
            })}
          </div>
        </div>
      </div>
    </div>
  );
};
