// Travas padrao do Electron para a janela do CPMA (B78). Igual no painel e no totem; mude os dois juntos.
// - nenhuma janela nova (window.open, target=_blank);
// - navegacao so para a propria tela (arquivo do dist ou o servidor do Vite em desenvolvimento);
// - de permissoes do Chromium, so a camera ('media'); o resto (microfone incluso, notificacao, local...) e negado.
const PERMISSOES = ['media'];

/** A URL e da propria tela: file: (o dist) ou uma das origens dadas (o Vite em desenvolvimento). */
function navegacaoPermitida(url, origens) {
  try {
    const alvo = new URL(url);
    return alvo.protocol === 'file:' || origens.includes(alvo.origin);
  } catch {
    return false;
  }
}

/** 'media' so com video: pedido que inclui audio e recusado. */
function permissaoAceita(permissao, detalhes) {
  if (!PERMISSOES.includes(permissao)) return false;
  const tipos = (detalhes && detalhes.mediaTypes) || [];
  return !tipos.includes('audio');
}

function aplicarTravas(janela, { origens = [] } = {}) {
  const tela = janela.webContents;
  tela.setWindowOpenHandler(() => ({ action: 'deny' }));
  const barrar = (evento, url) => {
    if (!navegacaoPermitida(url, origens)) evento.preventDefault();
  };
  tela.on('will-navigate', barrar);
  tela.on('will-redirect', barrar);
  tela.session.setPermissionRequestHandler((_tela, permissao, responder, detalhes) =>
    responder(permissaoAceita(permissao, detalhes)),
  );
  tela.session.setPermissionCheckHandler((_tela, permissao) => PERMISSOES.includes(permissao));
}

/** Origem do servidor do Vite, se a tela vem dele; senao, nenhuma. */
function origensDoDev(urlDoDev) {
  try {
    return urlDoDev ? [new URL(urlDoDev).origin] : [];
  } catch {
    return [];
  }
}

module.exports = { aplicarTravas, navegacaoPermitida, permissaoAceita, origensDoDev };
