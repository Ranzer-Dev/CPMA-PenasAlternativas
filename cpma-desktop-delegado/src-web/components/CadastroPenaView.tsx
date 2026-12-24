import React, { useState, useEffect } from 'react';
import {
  Usuario,
  Instituicao,
  Pena,
  EstimativaPenaResponse,
} from '../types';
import { api, ApiError, comNovasTentativas, novaChaveIdempotencia } from '../services/api';
import { formatarData } from '../utils/formatters';
import { hoje } from '../utils/datas';
import {
  Scale,
  Edit,
  Trash2,
  Check,
  AlertCircle,
} from 'lucide-react';
import { estimativaLocal, payloadDaPena, recusaDaPena, umaCasa } from '../cadastros/formularios';
import { CamposRecusados } from './CamposRecusados';

const DIAS_PADRAO = 'Segunda-feira (08:00 às 12:00); Quarta-feira (08:00 às 12:00)';

interface CadastroPenaViewProps {
  idUsuarioPreSelecionado?: number;
  onVoltar: () => void;
  onSalvo?: () => void;
}

/** Nome que a tela mostra para cada campo do pedido, na lista de campos recusados (B85). */
const ROTULOS_DA_PENA: Record<string, string> = {
  usuarioId: 'Apenado',
  instituicaoId: 'Instituição',
  tipoPena: 'Tipo de Pena',
  horasTotais: 'Horas Totais',
  horasSemanais: 'Horas Semanais',
  dataInicio: 'Data de Início',
  dataTermino: 'Data de Término',
  descricao: 'Descrição',
  atividadesAcordadas: 'Atividades Acordadas',
  diasSemanaEHorariosDisponivel: 'Dias e Horários',
};

export const CadastroPenaView: React.FC<CadastroPenaViewProps> = ({
  idUsuarioPreSelecionado,
  onVoltar,
  onSalvo,
}) => {
  const [penas, setPenas] = useState<Pena[]>([]);
  const [usuarios, setUsuarios] = useState<Usuario[]>([]);
  const [instituicoes, setInstituicoes] = useState<Instituicao[]>([]);

  // Form State
  const [idPena, setIdPena] = useState<number | undefined>();
  // Identifica este cadastro: so muda com o formulario limpo, para o reenvio apos uma falha nao criar outra pena.
  const [chave, setChave] = useState(novaChaveIdempotencia);
  const [usuarioId, setUsuarioId] = useState<number>(idUsuarioPreSelecionado || 0);
  const [instituicaoId, setInstituicaoId] = useState<number>(0);
  const [tipoPena, setTipoPena] = useState('Prestação de Serviços à Comunidade (PSC)');
  const [dataInicio, setDataInicio] = useState(hoje());
  const [dataTermino, setDataTermino] = useState('');
  const [horasTotais, setHorasTotais] = useState<number>(120);
  const [horasSemanais, setHorasSemanais] = useState<number>(8);
  const [descricao, setDescricao] = useState('');
  const [atividadesAcordadas, setAtividadesAcordadas] = useState('');
  const [diasSemanaEHorariosDisponivel, setDiasSemanaEHorariosDisponivel] = useState(DIAS_PADRAO);

  // null enquanto faltam horas ou data: nao mostra a estimativa anterior (B85)
  const [estimativa, setEstimativa] = useState<{ semanas: number; meses: number } | null>(null);

  const [erro, setErro] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const borda = (campo: string) => (fieldErrors[campo] ? 'border-red-500' : 'border-slate-300');
  const [sucesso, setSucesso] = useState<string | null>(null);
  const [salvando, setSalvando] = useState(false);

  const carregarDados = async () => {
    try {
      const [penasData, uList, iList] = await Promise.all([
        api.get<Pena[]>('/penas'),
        api.get<Usuario[]>('/usuarios'),
        api.get<Instituicao[]>('/instituicoes'),
      ]);

      setPenas(penasData || []);
      setUsuarios(uList || []);
      setInstituicoes(iList || []);
    } catch (e: any) {
      setErro(e?.message || 'Erro ao carregar dados de penas.');
    }
  };

  useEffect(() => {
    carregarDados();
  }, []);

  // O termino e calculado so pelo backend. Se ele nao responder, o campo fica vazio e a data sai ao salvar.
  useEffect(() => {
    if (horasTotais > 0 && horasSemanais > 0 && dataInicio) {
      const local = estimativaLocal(horasTotais, horasSemanais);
      setEstimativa(local);
      if (!idPena) setDataTermino('');

      let cancelado = false;
      comNovasTentativas(
        () => api.post<EstimativaPenaResponse>('/penas/estimativa', { horasTotais, horasSemanais, dataInicio }),
        () => cancelado,
      )
        .then((res) => {
          if (cancelado || !res) return;
          setEstimativa({ semanas: local.semanas, meses: umaCasa(res.tempoEstimadoMeses) });
          // so preenche o termino vazio: nao troca o gravado nem o que o delegado digitou
          setDataTermino((atual) => atual || res.dataTerminoEstimada || '');
        })
        .catch(() => undefined);

      return () => {
        cancelado = true;
      };
    }
    setEstimativa(null);
  }, [horasTotais, horasSemanais, dataInicio, idPena, chave]);

  const limparFormulario = () => {
    setChave(novaChaveIdempotencia());
    setIdPena(undefined);
    setUsuarioId(idUsuarioPreSelecionado || 0);
    setInstituicaoId(0);
    setDiasSemanaEHorariosDisponivel(DIAS_PADRAO);
    setTipoPena('Prestação de Serviços à Comunidade (PSC)');
    setDataInicio(hoje());
    setDataTermino('');
    setHorasTotais(120);
    setHorasSemanais(8);
    setDescricao('');
    setAtividadesAcordadas('');
    setFieldErrors({});
    setErro(null);
    setSucesso(null);
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErro(null);
    setFieldErrors({});
    setSucesso(null);

    const recusa = recusaDaPena({ usuarioId, instituicaoId, dataInicio, dataTermino });
    if (recusa) {
      setErro(recusa.erro);
      return;
    }

    setSalvando(true);
    try {
      const payload = payloadDaPena({
        usuarioId, instituicaoId, tipoPena, dataInicio, dataTermino, descricao,
        diasSemanaEHorariosDisponivel, atividadesAcordadas, horasSemanais, horasTotais,
      }, { edicao: !!idPena });

      if (idPena) {
        await api.put<Pena>(`/penas/${idPena}`, payload);
      } else {
        await api.post<Pena>('/penas', { ...payload, chaveIdempotencia: chave });
      }

      await carregarDados();
      if (!idPena) limparFormulario();
      setSucesso(idPena ? 'Pena atualizada com sucesso!' : 'Pena cadastrada com sucesso!');
      if (onSalvo) onSalvo();
    } catch (err: any) {
      if (err instanceof ApiError && err.fieldErrors) {
        setFieldErrors(err.fieldErrors);
      }
      if (err?.code === 'PENA_JA_CADASTRADA') await carregarDados();
      setErro(err?.message || 'Falha ao salvar pena.');
    } finally {
      setSalvando(false);
    }
  };

  const handleEditar = (p: Pena) => {
    setIdPena(p.idPena);
    setUsuarioId(p.usuarioId);
    setInstituicaoId(p.instituicaoPrincipalId);
    setTipoPena(p.tipoPena);
    setDataInicio(p.dataInicio);
    setDataTermino(p.dataTermino || '');
    setHorasTotais(p.horasTotais);
    setHorasSemanais(p.horasSemanais);
    setDescricao(p.descricao || '');
    setAtividadesAcordadas(p.atividadesAcordadas || '');
    setDiasSemanaEHorariosDisponivel(p.diasSemanaEHorariosDisponivel || '');
    setFieldErrors({});
    setErro(null);
    setSucesso(null);
  };

  const handleExcluir = async (id: number) => {
    if (!confirm('Excluir esta pena? Não dá para desfazer. Pena com horas lançadas não pode ser excluída.')) return;
    setErro(null);
    setSucesso(null);
    try {
      await api.delete(`/penas/${id}`);
      await carregarDados();
      if (idPena === id) limparFormulario();
      setSucesso('Pena excluída com sucesso.');
    } catch (e: any) {
      setErro(e?.message || 'Erro ao excluir pena.');
    }
  };

  return (
    <div className="max-w-6xl mx-auto px-4 py-8 space-y-8">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h2 className="text-2xl font-bold text-slate-900 flex items-center space-x-2">
            <Scale className="w-6 h-6 text-rose-600" />
            <span>{idPena ? 'Editar Pena Alternativa' : 'Cadastro de Pena Alternativa'}</span>
          </h2>
          <p className="text-xs text-slate-500 mt-1">
            Vincule apenado e instituição, defina a carga horária e cronograma da execução penal
          </p>
        </div>
        <button
          onClick={onVoltar}
          className="px-4 py-2 border border-slate-300 rounded-lg text-xs font-semibold text-slate-700 hover:bg-slate-50 cursor-pointer self-start sm:self-auto"
        >
          Voltar
        </button>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-8">
        {/* Form (7 cols) */}
        <div className="lg:col-span-7 bg-white rounded-2xl p-6 sm:p-8 border border-slate-200 shadow-sm space-y-6">
          <div className="flex items-center justify-between pb-3 border-b border-slate-100">
            <h3 className="font-bold text-slate-900 text-sm">Dados da Execução Penal</h3>
            {idPena && (
              <button
                onClick={limparFormulario}
                className="text-xs font-semibold text-rose-600 hover:underline cursor-pointer"
              >
                + Nova Pena
              </button>
            )}
          </div>

          {erro && (
            <div className="p-3 bg-red-50 border border-red-200 text-red-700 text-xs rounded-lg flex items-center space-x-2">
              <AlertCircle className="w-4 h-4 shrink-0 text-red-600" />
              <span>{erro}</span>
            </div>
          )}
          <CamposRecusados erros={fieldErrors} rotulos={ROTULOS_DA_PENA} />

          {sucesso && (
            <div className="p-3 bg-emerald-50 border border-emerald-200 text-emerald-700 text-xs rounded-lg flex items-center space-x-2">
              <Check className="w-4 h-4 shrink-0 text-emerald-600" />
              <span>{sucesso}</span>
            </div>
          )}

          <form onSubmit={handleSubmit} className="space-y-4">
            {/* Apenado e Instituição */}
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <div>
                <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                  Apenado Selecionado *
                </label>
                <select
                  value={usuarioId}
                  onChange={(e) => setUsuarioId(Number(e.target.value))}
                  disabled={!!idPena}
                  title={idPena ? 'O apenado de uma pena já cadastrada não muda.' : undefined}
                  className={`w-full px-3 py-2 border rounded-lg text-xs bg-white focus:ring-2 focus:ring-rose-500 focus:outline-hidden ${
                    fieldErrors.usuarioId ? 'border-red-500' : 'border-slate-300'
                  }`}
                  required
                >
                  <option value={0}>Selecione um apenado...</option>
                  {usuarios.map((u) => (
                    <option key={u.idUsuario} value={u.idUsuario}>
                      {u.nome} ({u.codigo})
                    </option>
                  ))}
                </select>
              </div>

              <div>
                <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                  Instituição Conveniada *
                </label>
                <select
                  value={instituicaoId}
                  onChange={(e) => setInstituicaoId(Number(e.target.value))}
                  className={`w-full px-3 py-2 border rounded-lg text-xs bg-white focus:ring-2 focus:ring-rose-500 focus:outline-hidden ${
                    fieldErrors.instituicaoId ? 'border-red-500' : 'border-slate-300'
                  }`}
                  required
                >
                  <option value={0}>Selecione a instituição...</option>
                  {instituicoes.map((i) => (
                    <option key={i.idInstituicao} value={i.idInstituicao}>
                      {i.nome} ({i.bairro || i.cidade})
                    </option>
                  ))}
                </select>
              </div>
            </div>

            {/* Tipo de Pena */}
            <div>
              <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                Tipo de Pena Alternativa *
              </label>
              <input
                type="text"
                value={tipoPena}
                onChange={(e) => setTipoPena(e.target.value)}
                placeholder="Ex: Prestação de Serviços à Comunidade (PSC)"
                className={`w-full px-3.5 py-2 border ${borda('tipoPena')} rounded-lg text-sm focus:ring-2 focus:ring-rose-500 focus:outline-hidden`}
                required
              />
            </div>

            {/* Horas Totais, Horas Semanais, Duração Calculada */}
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              <div>
                <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                  Horas Totais *
                </label>
                <input
                  type="number"
                  min={1}
                  max={5000}
                  value={horasTotais}
                  onChange={(e) => { setHorasTotais(Number(e.target.value)); setDataTermino(''); }}
                  className={`w-full px-3 py-2 border ${borda('horasTotais')} rounded-lg text-sm font-bold text-slate-800 focus:ring-2 focus:ring-rose-500 focus:outline-hidden`}
                  required
                />
              </div>

              <div>
                <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                  Horas Semanais *
                </label>
                <input
                  type="number"
                  min={1}
                  max={44}
                  value={horasSemanais}
                  onChange={(e) => { setHorasSemanais(Number(e.target.value)); setDataTermino(''); }}
                  className={`w-full px-3 py-2 border ${borda('horasSemanais')} rounded-lg text-sm font-bold text-slate-800 focus:ring-2 focus:ring-rose-500 focus:outline-hidden`}
                  required
                />
              </div>

              <div className="bg-rose-50/70 p-2.5 rounded-lg border border-rose-200 text-center flex flex-col justify-center">
                <span className="text-3xs font-bold text-rose-800 uppercase">Tempo Estimado</span>
                <p className="text-base font-black text-rose-700">
                  {estimativa ? `${estimativa.semanas} semanas (${estimativa.meses} meses)` : 'Informe as horas'}
                </p>
              </div>
            </div>

            {/* Datas */}
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <div>
                <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                  Data de Início *
                </label>
                <input
                  type="date"
                  value={dataInicio}
                  onChange={(e) => { setDataInicio(e.target.value); setDataTermino(''); }}
                  className="w-full px-3 py-2 border border-slate-300 rounded-lg text-sm focus:ring-2 focus:ring-rose-500 focus:outline-hidden"
                  required
                />
              </div>
              <div>
                <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                  Término Previsto (calculado)
                </label>
                <input
                  type="date"
                  value={dataTermino}
                  onChange={(e) => setDataTermino(e.target.value)}
                  className="w-full px-3 py-2 border border-slate-300 rounded-lg text-sm bg-slate-50 text-slate-700 focus:ring-2 focus:ring-rose-500 focus:outline-hidden"
                />
                {!dataTermino && (
                  <p className="text-xs text-slate-500 mt-1">Será calculado pelo servidor ao salvar.</p>
                )}
              </div>
            </div>

            {/* Dias e horários disponíveis */}
            <div>
              <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                Dias da Semana e Horários Acordados
              </label>
              <input
                type="text"
                value={diasSemanaEHorariosDisponivel}
                onChange={(e) => setDiasSemanaEHorariosDisponivel(e.target.value)}
                placeholder="Ex: Segunda e Quarta das 08:00 às 12:00"
                className="w-full px-3 py-2 border border-slate-300 rounded-lg text-xs focus:ring-2 focus:ring-rose-500 focus:outline-hidden"
              />
            </div>

            {/* Atividades Acordadas */}
            <div>
              <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                Atividades Acordadas na Instituição
              </label>
              <textarea
                value={atividadesAcordadas}
                onChange={(e) => setAtividadesAcordadas(e.target.value)}
                rows={2}
                placeholder="Ex: Pintura, capina, apoio na organização do refeitório e jardinagem..."
                className="w-full px-3 py-2 border border-slate-300 rounded-lg text-xs focus:ring-2 focus:ring-rose-500 focus:outline-hidden"
              />
            </div>

            {/* Descrição / Processo */}
            <div>
              <label className="block text-xs font-bold text-slate-700 uppercase mb-1">
                Dados do Processo / Observações Judiciais
              </label>
              <input
                type="text"
                value={descricao}
                onChange={(e) => setDescricao(e.target.value)}
                placeholder="Ex: Processo nº 0004521-82.2024.8.26.0663 - Vara Criminal"
                className="w-full px-3 py-2 border border-slate-300 rounded-lg text-xs focus:ring-2 focus:ring-rose-500 focus:outline-hidden"
              />
            </div>

            {/* Submit */}
            <div className="flex items-center justify-end space-x-3 pt-3">
              <button
                type="button"
                onClick={limparFormulario}
                className="px-4 py-2 border border-slate-300 rounded-xl text-xs font-semibold text-slate-600 hover:bg-slate-50 cursor-pointer"
              >
                Limpar
              </button>
              <button
                type="submit"
                disabled={salvando}
                className="px-6 py-2 bg-rose-600 hover:bg-rose-700 text-white rounded-xl text-xs font-bold shadow-xs transition-colors cursor-pointer disabled:opacity-50"
              >
                {salvando ? 'Salvando...' : idPena ? 'Salvar Alterações' : 'Cadastrar Pena'}
              </button>
            </div>
          </form>
        </div>

        {/* Existing Penas List (5 cols) */}
        <div className="lg:col-span-5 bg-white rounded-2xl p-6 border border-slate-200 shadow-sm space-y-4">
          <div className="flex items-center justify-between pb-3 border-b border-slate-100">
            <h3 className="font-bold text-slate-900 text-sm">Penas Registradas</h3>
            <span className="text-xs font-semibold px-2 py-0.5 rounded-full bg-rose-50 text-rose-700">
              {penas.length}
            </span>
          </div>

          <div className="space-y-3 max-h-[550px] overflow-y-auto pr-1">
            {penas.map((p) => (
              <div
                key={p.idPena}
                className={`p-4 rounded-xl border transition-all ${
                  idPena === p.idPena
                    ? 'border-rose-500 bg-rose-50/40'
                    : 'border-slate-200 hover:border-slate-300 bg-white'
                }`}
              >
                <div className="flex items-start justify-between">
                  <div>
                    <h4 className="text-xs font-bold text-slate-900">
                      {p.usuarioNome || `Apenado #${p.usuarioId}`}
                    </h4>
                    <p className="text-2xs text-rose-700 font-semibold mt-0.5">{p.tipoPena}</p>
                  </div>
                  <div className="flex items-center space-x-1">
                    <button
                      onClick={() => handleEditar(p)}
                      title="Editar"
                      className="p-1 text-slate-600 hover:text-rose-600 hover:bg-slate-100 rounded-md cursor-pointer"
                    >
                      <Edit className="w-3.5 h-3.5" />
                    </button>
                    <button
                      onClick={() => handleExcluir(p.idPena)}
                      title="Excluir"
                      className="p-1 text-slate-400 hover:text-red-600 hover:bg-red-50 rounded-md cursor-pointer"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </div>
                </div>

                <div className="mt-2 text-2xs text-slate-600 space-y-0.5">
                  <p>
                    Instituição:{' '}
                    <strong className="text-slate-800">
                      {p.instituicaoPrincipalNome || 'Não localizada'}
                    </strong>
                  </p>
                  <p>
                    Carga Horária:{' '}
                    <strong className="text-slate-800">{p.horasTotais}h totais</strong> (
                    {p.horasSemanais}h/sem)
                  </p>
                  <p>
                    Período: {formatarData(p.dataInicio)} até {formatarData(p.dataTermino)}
                  </p>
                </div>
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
};
