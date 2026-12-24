const fs = require('fs');
const { randomBytes, scryptSync, timingSafeEqual } = require('crypto');

const MAX_ERROS = 5;
const BLOQUEIO_MS = 60_000;
const SESSAO_MS = 5 * 60_000;

/**
 * PIN do operador do totem. Fica aqui, no processo principal, porque a tela do apenado nao e barreira: quem
 * chamasse os handlers direto sairia do quiosque. O arquivo guarda so o resumo do PIN. PIN esquecido: apague o
 * arquivo pelo Windows e o totem pede um novo ao abrir.
 */
function criarOperador({ arquivo, agora = Date.now }) {
  let erros = 0;
  let bloqueadoAte = 0;
  let liberadoAte = 0;

  // Arquivo ilegivel conta como PIN definido: estragar o arquivo nao pode liberar um PIN novo.
  const ler = () => {
    try {
      return JSON.parse(fs.readFileSync(arquivo, 'utf8')) || {};
    } catch (err) {
      return err.code === 'ENOENT' ? null : {};
    }
  };
  const resumo = (pin, sal) => scryptSync(pin, Buffer.from(sal, 'hex'), 32);
  const confere = (pin) => {
    const { sal, hash } = ler() || {};
    return typeof sal === 'string' && typeof hash === 'string' && hash.length === 64 && timingSafeEqual(resumo(pin, sal), Buffer.from(hash, 'hex'));
  };

  const operador = {
    definido: () => ler() !== null,
    liberado: () => agora() < liberadoAte,
    sair: () => {
      liberadoAte = 0;
    },
    /** Sem PIN, qualquer um define (primeira abertura, com o operador presente). Depois, so com a area liberada. */
    definir(pin) {
      if (operador.definido() && !operador.liberado()) return { ok: false, motivo: 'Digite o PIN atual antes de trocar.' };
      if (!/^\d{6}$/.test(String(pin))) return { ok: false, motivo: 'O PIN precisa ter 6 números.' };
      const sal = randomBytes(16).toString('hex');
      try {
        fs.writeFileSync(arquivo, JSON.stringify({ sal, hash: resumo(String(pin), sal).toString('hex') }), { mode: 0o600 });
      } catch (err) {
        return { ok: false, motivo: `Não foi possível gravar o PIN: ${err.message}` };
      }
      return { ok: true };
    },
    entrar(pin) {
      const espera = Math.ceil((bloqueadoAte - agora()) / 1000);
      if (espera > 0) return { ok: false, motivo: `Muitas tentativas. Aguarde ${espera} segundos.` };
      if (!confere(String(pin))) {
        erros += 1;
        if (erros >= MAX_ERROS) {
          erros = 0;
          bloqueadoAte = agora() + BLOQUEIO_MS;
        }
        return { ok: false, motivo: 'PIN incorreto.' };
      }
      erros = 0;
      liberadoAte = agora() + SESSAO_MS;
      return { ok: true };
    },
  };
  return operador;
}

module.exports = { criarOperador };
