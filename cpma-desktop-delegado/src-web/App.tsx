import React, { useState, useEffect, useRef } from 'react';
import { Administrador, Usuario, ViewDelegado } from './types';
import {
  api,
  carregarSessaoAdmin,
  comNovasTentativas,
  initApiBaseUrl,
  limparSessaoAdmin,
  setOnUnauthorizedHandler,
} from './services/api';
import { Sidebar } from './components/Sidebar';
import { HeaderSaaS } from './components/HeaderSaaS';
import { LoginView } from './components/LoginView';
import { ModoSenha, SenhaView } from './components/SenhaView';
import { BuscaDoTopo, DashboardView } from './components/DashboardView';
import { DetalheApenadoView } from './components/DetalheApenadoView';
import { CadastroUsuarioView } from './components/CadastroUsuarioView';
import { CadastroInstituicaoView } from './components/CadastroInstituicaoView';
import { CadastroPenaView } from './components/CadastroPenaView';
import { CadastroRegistroDeTrabalhoView } from './components/CadastroRegistroDeTrabalhoView';
import { IdentificacaoFacialView } from './components/IdentificacaoFacialView';
import { AuditoriaView } from './components/AuditoriaView';

export const App: React.FC = () => {
  const [adminLogado, setAdminLogado] = useState<Administrador | null>(() =>
    carregarSessaoAdmin()
  );
  const [telaLogin, setTelaLogin] = useState<{ modo: 'login' | ModoSenha; cpf?: string; aviso?: string }>({ modo: 'login' });
  const [viewAtual, setViewAtual] = useState<ViewDelegado>('dashboard');
  const [apenadoSelecionado, setApenadoSelecionado] = useState<Usuario | null>(null);
  const [usuarioParaEditar, setUsuarioParaEditar] = useState<Usuario | null>(null);
  const [idUsuarioPreSelecionado, setIdUsuarioPreSelecionado] = useState<number | undefined>();
  const [idPenaPreSelecionada, setIdPenaPreSelecionada] = useState<number | undefined>();
  const [sidebarCollapsed, setSidebarCollapsed] = useState<boolean>(false);
  const [termoBuscaGlobal, setTermoBuscaGlobal] = useState<string>('');
  const [buscaDoTopo, setBuscaDoTopo] = useState<BuscaDoTopo | null>(null);
  const vezDaBusca = useRef(0);

  const [avisoLogin, setAvisoLogin] = useState<string | null>(null);
  // Nenhuma tela chama o servidor antes de o endereco do Electron (CPMA_API_URL) chegar: o IPC e assincrono e,
  // sem esperar, a primeira carga ia para o 127.0.0.1 padrao (B92).
  const [enderecoPronto, setEnderecoPronto] = useState(false);

  // Quem entrar depois comeca do zero: nada do que o anterior abriu ou buscou fica na memoria.
  const esquecerTelas = () => {
    setAdminLogado(null);
    setViewAtual('dashboard');
    setApenadoSelecionado(null);
    setUsuarioParaEditar(null);
    setIdUsuarioPreSelecionado(undefined);
    setIdPenaPreSelecionada(undefined);
    setTermoBuscaGlobal('');
    setBuscaDoTopo(null);
  };

  useEffect(() => {
    initApiBaseUrl().finally(() => setEnderecoPronto(true));
    setOnUnauthorizedHandler(() => {
      esquecerTelas();
      setAvisoLogin('Sua sessão expirou. Faça login novamente. O que não foi salvo se perdeu.');
    });
    return () => {
      setOnUnauthorizedHandler(null);
    };
  }, []);

  // Banco sem administrador: em vez do login, a tela que cria a primeira conta.
  useEffect(() => {
    if (adminLogado) return;
    let cancelado = false;
    initApiBaseUrl()
      .then(() => comNovasTentativas(() => api.get<{ pendente: boolean }>('/auth/primeiro-acesso'), () => cancelado))
      .then((r) => {
        if (!cancelado && r?.pendente) setTelaLogin({ modo: 'primeiro' });
      })
      .catch(() => {
        // servidor fora do ar: a tela de login mostra o erro ao tentar entrar
      });
    return () => {
      cancelado = true;
    };
  }, [adminLogado]);

  const handleLoginSuccess = (admin: Administrador) => {
    setAvisoLogin(null);
    setTelaLogin({ modo: 'login' });
    setAdminLogado(admin);
    setViewAtual('dashboard');
  };

  const handleLogout = () => {
    limparSessaoAdmin();
    esquecerTelas();
    setAvisoLogin(null);
  };

  const handleNavigate = (view: ViewDelegado) => {
    // Pelo menu ninguem foi escolhido: quem estava aberto antes nao pode vir selecionado.
    setUsuarioParaEditar(null);
    setIdUsuarioPreSelecionado(undefined);
    setIdPenaPreSelecionada(undefined);
    setViewAtual(view);
  };

  const handleSelecionarApenado = (u: Usuario) => {
    setApenadoSelecionado(u);
    setViewAtual('detalhe');
  };

  const handleEditarApenado = (u: Usuario) => {
    setUsuarioParaEditar(u);
    setViewAtual('usuarios');
  };

  const handleNovoPonto = (idUsuario: number, idPena?: number) => {
    setIdUsuarioPreSelecionado(idUsuario);
    setIdPenaPreSelecionada(idPena);
    setViewAtual('pontos');
  };

  const handleNovaPena = (idUsuario: number) => {
    setIdUsuarioPreSelecionado(idUsuario);
    setViewAtual('penas');
  };

  // A busca do topo e feita pelo Painel de Controle: um resultado abre a ficha,
  // varios viram a lista para escolher, nenhum mostra o aviso.
  const handleBuscarGlobalSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const termo = termoBuscaGlobal.trim();
    if (!termo) return;
    vezDaBusca.current += 1;
    setBuscaDoTopo({ termo, vez: vezDaBusca.current });
    handleNavigate('dashboard');
  };

  if (!enderecoPronto) {
    return <div className="min-h-screen bg-slate-100 flex items-center justify-center text-sm text-slate-500">Conectando ao servidor…</div>;
  }

  if (!adminLogado) {
    if (telaLogin.modo !== 'login') {
      return (
        <SenhaView
          modo={telaLogin.modo}
          cpfInicial={telaLogin.cpf}
          aviso={telaLogin.aviso}
          onVoltar={() => setTelaLogin({ modo: 'login' })}
          onEntrar={handleLoginSuccess}
        />
      );
    }
    return (
      <LoginView
        aviso={avisoLogin}
        onLoginSuccess={handleLoginSuccess}
        onNavigateRedefinir={() => setTelaLogin({ modo: 'redefinir' })}
        onTrocarSenha={(cpf, aviso) => setTelaLogin({ modo: 'trocar', cpf, aviso })}
      />
    );
  }

  return (
    <div className="flex h-screen w-screen overflow-hidden bg-slate-50 font-sans text-slate-800 antialiased">
      {/* SaaS Sidebar */}
      <Sidebar
        admin={adminLogado}
        currentView={viewAtual}
        onNavigate={handleNavigate}
        onLogout={handleLogout}
        collapsed={sidebarCollapsed}
        onToggleCollapse={() => setSidebarCollapsed(!sidebarCollapsed)}
      />

      {/* Main Workspace with Topbar */}
      <div className="flex-1 flex flex-col min-w-0 overflow-hidden bg-slate-50/60">
        <HeaderSaaS
          currentView={viewAtual}
          onNavigate={handleNavigate}
          termoBusca={termoBuscaGlobal}
          onTermoBuscaChange={setTermoBuscaGlobal}
          onBuscarSubmit={handleBuscarGlobalSubmit}
          subtitulo={
            viewAtual === 'detalhe' && apenadoSelecionado
              ? apenadoSelecionado.nome
              : undefined
          }
        />

        {/* Scrollable Main Content */}
        <main className="flex-1 overflow-y-auto p-4 sm:p-6 lg:p-8">
          <div className="max-w-7xl mx-auto">
            {viewAtual === 'dashboard' && (
              <DashboardView
                onNavigate={handleNavigate}
                onSelecionarApenado={handleSelecionarApenado}
                buscaDoTopo={buscaDoTopo}
                onBuscaDoTopoAplicada={() => setBuscaDoTopo(null)}
              />
            )}

            {viewAtual === 'detalhe' && apenadoSelecionado && (
              <DetalheApenadoView
                key={apenadoSelecionado.idUsuario}
                usuario={apenadoSelecionado}
                adminId={adminLogado.adminId}
                onVoltar={() => setViewAtual('dashboard')}
                onEditarUsuario={handleEditarApenado}
                onNovoPonto={handleNovoPonto}
                onNovaPena={handleNovaPena}
              />
            )}

            {viewAtual === 'usuarios' && (
              <CadastroUsuarioView
                adminId={adminLogado.adminId}
                usuarioParaEditar={usuarioParaEditar}
                onVoltar={() => setViewAtual('dashboard')}
                onSalvo={() => {
                  setUsuarioParaEditar(null);
                }}
              />
            )}

            {viewAtual === 'instituicoes' && (
              <CadastroInstituicaoView onVoltar={() => setViewAtual('dashboard')} />
            )}

            {viewAtual === 'penas' && (
              <CadastroPenaView
                idUsuarioPreSelecionado={idUsuarioPreSelecionado}
                onVoltar={() => setViewAtual('dashboard')}
                onSalvo={() => setViewAtual('dashboard')}
              />
            )}

            {viewAtual === 'pontos' && (
              <CadastroRegistroDeTrabalhoView
                idUsuarioPreSelecionado={idUsuarioPreSelecionado}
                idPenaPreSelecionada={idPenaPreSelecionada}
                onVoltar={() => setViewAtual('dashboard')}
                onSalvo={() => setViewAtual('dashboard')}
              />
            )}

            {viewAtual === 'facial' && (
              <IdentificacaoFacialView
                onVoltar={() => setViewAtual('dashboard')}
                onAbrirDetalhe={handleSelecionarApenado}
              />
            )}

            {viewAtual === 'auditoria' && (
              <AuditoriaView onVoltar={() => setViewAtual('dashboard')} />
            )}
          </div>
        </main>
      </div>
    </div>
  );
};
