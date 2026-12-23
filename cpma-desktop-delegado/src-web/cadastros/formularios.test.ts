import { describe, expect, it } from 'vitest';
import {
  comDisponibilidade,
  estimativaLocal,
  FormInstituicao,
  FormPena,
  FormUsuario,
  payloadDaInstituicao,
  payloadDaPena,
  payloadDoUsuario,
  proximoCodigoApenado,
  recusaDaInstituicao,
  recusaDaPena,
  recusaDoUsuario,
  semDisponibilidade,
} from './formularios';

const USUARIO: FormUsuario = {
  codigo: '', nome: '  Jose Pereira ', cpf: '529.982.247-25', dataNascimento: '', telefone: '(15) 99123-4567',
  endereco: ' ', bairro: ' Centro ', cidade: '', uf: 'sp ', cep: '18110-000', nacionalidade: ' ', observacao: '', foto: '',
};

describe('apenado', () => {
  it.each([
    [{ nome: ' ', cpf: '52998224725' }, 'O campo Nome é obrigatório.', { nome: 'O nome completo é obrigatório.' }],
    [{ nome: 'Jose', cpf: '529.982.247' }, 'Informe um CPF válido com 11 dígitos.', { cpf: 'O CPF deve conter 11 dígitos.' }],
    [{ nome: 'Jose', cpf: '' }, 'Informe um CPF válido com 11 dígitos.', { cpf: 'O CPF deve conter 11 dígitos.' }],
    [{ nome: 'Jose', cpf: '529.982.247-26' }, 'O CPF informado possui dígitos verificadores inválidos.', { cpf: 'CPF inválido.' }],
  ])('recusa %j', (form, erro, campos) => {
    expect(recusaDoUsuario(form)).toEqual({ erro, campos });
  });

  it('aceita nome e CPF validos', () => {
    expect(recusaDoUsuario(USUARIO)).toBeNull();
  });

  it('monta o pedido com so digitos e campos vazios omitidos, sem inventar cidade nem nacionalidade (B87)', () => {
    expect(payloadDoUsuario(USUARIO, 9, 7)).toEqual({
      codigo: 'PENA-010', nome: 'Jose Pereira', cpf: '52998224725', dataNascimento: undefined,
      telefone: '15991234567', endereco: undefined, bairro: 'Centro', cidade: undefined, uf: 'SP',
      cep: '18110000', nacionalidade: undefined, observacao: undefined, foto: undefined, adminId: 7,
    });
  });

  it('mantem o codigo informado e usa o admin 1 sem sessao', () => {
    const p = payloadDoUsuario({ ...USUARIO, codigo: ' PENA-777 ', cidade: 'Sorocaba', uf: 'rj', foto: 'data:x' }, 0);
    expect([p.codigo, p.cidade, p.uf, p.foto, p.adminId]).toEqual(['PENA-777', 'Sorocaba', 'RJ', 'data:x', 1]);
  });

  it('a versao que o formulario abriu vai junto; no cadastro nao ha versao (B59)', () => {
    expect(payloadDoUsuario({ ...USUARIO, versao: 4 }, 0).versao).toBe(4);
    expect(payloadDoUsuario(USUARIO, 0).versao).toBeUndefined();
  });

  it('foto vazia so vai quando o delegado clicou em Remover (B20)', () => {
    expect(payloadDoUsuario({ ...USUARIO, foto: '' }, 0).foto).toBeUndefined();
    expect(payloadDoUsuario({ ...USUARIO, foto: '', fotoRemovida: true }, 0).foto).toBe('');
    expect(payloadDoUsuario({ ...USUARIO, foto: 'data:y', fotoRemovida: true }, 0).foto).toBe('data:y');
  });

  it('codigo sugerido com 3 digitos', () => {
    expect(proximoCodigoApenado(0)).toBe('PENA-001');
    expect(proximoCodigoApenado(41)).toBe('PENA-042');
    expect(proximoCodigoApenado(999)).toBe('PENA-1000');
  });
});

const INSTITUICAO: FormInstituicao = {
  nome: ' Escola ', endereco: '', bairro: '', cidade: ' ', uf: '', cep: '18110000', responsavel: ' Ana ', telefone: '', tipoId: 2,
};

describe('instituicao', () => {
  it('recusa sem nome e sem tipo', () => {
    expect(recusaDaInstituicao({ nome: '', tipoId: 2 })).toEqual({
      erro: 'O nome da instituição é obrigatório.', campos: { nome: 'O nome da instituição é obrigatório.' },
    });
    expect(recusaDaInstituicao({ nome: 'Escola', tipoId: 0 })).toEqual({ erro: 'Selecione ou crie um tipo de instituição.', campos: {} });
    expect(recusaDaInstituicao(INSTITUICAO)).toBeNull();
  });

  it('monta o pedido; cidade e UF vazias nao viram Votorantim - SP (B87)', () => {
    const disp = [{ diaSemana: 'Segunda', horaInicio1: '08:00' }];
    expect(payloadDaInstituicao(INSTITUICAO, disp)).toEqual({
      nome: 'Escola', endereco: undefined, bairro: undefined, cidade: undefined, uf: undefined, cep: '18110000',
      responsavel: 'Ana', telefone: undefined, tipoId: 2, disponibilidades: disp,
    });
  });

  it('um horario por dia: incluir de novo substitui; horario vazio vira undefined', () => {
    let lista = comDisponibilidade([], { diaSemana: 'Segunda', horaInicio1: '08:00', horaFim1: '12:00', horaInicio2: '', horaFim2: '' });
    lista = comDisponibilidade(lista, { diaSemana: 'Terca', horaInicio1: '13:00' });
    lista = comDisponibilidade(lista, { diaSemana: 'Segunda', horaInicio1: '09:00' });
    expect(lista).toEqual([
      { diaSemana: 'Terca', horaInicio1: '13:00', horaFim1: undefined, horaInicio2: undefined, horaFim2: undefined },
      { diaSemana: 'Segunda', horaInicio1: '09:00', horaFim1: undefined, horaInicio2: undefined, horaFim2: undefined },
    ]);
    expect(semDisponibilidade(lista, 'Segunda').map((d) => d.diaSemana)).toEqual(['Terca']);
    const completo = { diaSemana: 'Quarta', horaInicio1: '08:00', horaFim1: '12:00', horaInicio2: '13:00', horaFim2: '17:00' };
    expect(comDisponibilidade([], completo)).toEqual([completo]);
  });
});

const PENA: FormPena = {
  usuarioId: 10, instituicaoId: 3, tipoPena: ' PSC ', dataInicio: '2024-03-01', dataTermino: ' ',
  descricao: '', diasSemanaEHorariosDisponivel: ' Seg ', atividadesAcordadas: '', horasSemanais: 8, horasTotais: 120,
};

describe('pena', () => {
  it('recusa sem apenado e sem instituicao', () => {
    expect(recusaDaPena({ ...PENA, usuarioId: 0 })).toEqual({ erro: 'Selecione um apenado.', campos: {} });
    expect(recusaDaPena({ ...PENA, instituicaoId: 0 })).toEqual({ erro: 'Selecione uma instituição parceira.', campos: {} });
    expect(recusaDaPena(PENA)).toBeNull();
  });

  it('recusa termino antes do inicio; no mesmo dia pode', () => {
    expect(recusaDaPena({ ...PENA, dataTermino: '2024-02-29' })?.erro).toBe('O término não pode ser antes do início.');
    expect(recusaDaPena({ ...PENA, dataTermino: '2024-03-01' })).toBeNull();
  });

  it('monta o pedido; termino em branco vai como null', () => {
    expect(payloadDaPena(PENA)).toEqual({
      usuarioId: 10, instituicaoId: 3, tipoPena: 'PSC', dataInicio: '2024-03-01', dataTermino: null,
      descricao: undefined, diasSemanaEHorariosDisponivel: 'Seg', atividadesAcordadas: undefined, horasSemanais: 8, horasTotais: 120,
    });
    expect(payloadDaPena({ ...PENA, dataTermino: '2024-09-01' }).dataTermino).toBe('2024-09-01');
  });

  it('na edicao, texto apagado vai como vazio para o servidor apagar', () => {
    const p = payloadDaPena({ ...PENA, descricao: '  ', diasSemanaEHorariosDisponivel: '' }, { edicao: true });
    expect([p.descricao, p.diasSemanaEHorariosDisponivel, p.atividadesAcordadas]).toEqual(['', '', '']);
  });

  it('estimativa local: semanas arredondadas para cima, meses com 1 casa', () => {
    expect(estimativaLocal(120, 8)).toEqual({ semanas: 15, meses: 3.8 });
    expect(estimativaLocal(100, 8)).toEqual({ semanas: 13, meses: 3.1 });
  });
});
