// Confere a documentacao para LLM contra o codigo: caminhos, simbolos, links e tamanho.
// Uso: node scripts/verificar-docs-ia.mjs   (sai com 1 se achar problema)
import { execFileSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { basename, dirname, join, normalize } from 'node:path';
import { fileURLToPath } from 'node:url';

const raiz = join(dirname(fileURLToPath(import.meta.url)), '..');
const git = (...args) => execFileSync('git', ['-C', raiz, 'ls-files', ...args], { encoding: 'utf8' }).split('\n').filter(Boolean);
const arquivos = [...git(), ...git('-o', '--exclude-standard')].filter((a) => existsSync(join(raiz, a)));
const ler = (a) => readFileSync(join(raiz, a), 'utf8');

const docs = arquivos.filter((a) => a === 'CLAUDE.md' || /^(docs\/ia|\.claude\/rules)\/.+\.md$/.test(a));
const limite = (doc) => (doc === 'CLAUDE.md' ? 120 : 150);

/** Arquivos de codigo pelo nome sem extensao: PenaService -> .../PenaService.java */
const porNome = new Map();
for (const a of arquivos.filter((x) => /\.(java|tsx?|py|cjs|mjs|js)$/.test(x))) {
  const nome = basename(a).replace(/\.[^.]+$/, '');
  porNome.set(nome, [...(porNome.get(nome) ?? []), a]);
}

const CAMINHO = /^[\w.@-]+(\/[\w.@*-]+)*\/?$/;
const EXTENSAO = /\.(java|tsx?|py|cjs|mjs|js|json|md|html|sql|xml|yml|properties|bat|ps1|ini|txt)$/;

function existe(caminho) {
  if (caminho.includes('*')) {
    const padrao = new RegExp(`^${caminho.replace(/[.+]/g, '\\$&').replace(/\*\*\/?/g, '\0').replace(/\*/g, '[^/]*').replaceAll('\0', '.*')}$`);
    return arquivos.some((a) => padrao.test(a));
  }
  return existsSync(join(raiz, caminho));
}

function problemas(doc) {
  const texto = ler(doc);
  const achados = [];
  const linhas = texto.trimEnd().split('\n').length;
  if (linhas > limite(doc)) achados.push(`${linhas} linhas (limite ${limite(doc)})`);

  const [, cabecalho = ''] = texto.match(/^---\n([\s\S]*?)\n---/) ?? [];
  if (doc.startsWith('docs/ia/') && !/^assunto:/m.test(cabecalho)) achados.push('sem cabecalho "assunto"');
  for (const [, item] of cabecalho.matchAll(/^\s+- "?([^"\n]+?)"?$/gm)) {
    if (!existe(item)) achados.push(`cabecalho cita caminho inexistente: ${item}`);
  }

  const corpo = texto.replace(/```[\s\S]*?```/g, '');
  for (const [, codigo] of corpo.matchAll(/`([^`\n]+)`/g)) {
    if (CAMINHO.test(codigo) && codigo.includes('/') && (EXTENSAO.test(codigo) || codigo.endsWith('/'))) {
      if (!existe(codigo) && !existe(join(dirname(doc), codigo))) achados.push(`caminho inexistente: ${codigo}`);
      continue;
    }
    if (/^\w+\.(java|tsx?|py|sql|json)$/.test(codigo) && !arquivos.some((a) => basename(a) === codigo)) {
      achados.push(`arquivo inexistente: ${codigo}`);
      continue;
    }
    const [, dono, membro] = codigo.match(/^(\w+)\.(\w+)(\(.*\))?$/) ?? [];
    const fontes = porNome.get(dono);
    if (fontes && !EXTENSAO.test(codigo) && !fontes.some((a) => new RegExp(`\\b${membro}\\b`).test(ler(a)))) {
      achados.push(`simbolo inexistente: ${codigo}`);
    }
  }

  for (const [, destino] of corpo.matchAll(/\]\((?!https?:|#)([^)#\s]+)[^)]*\)/g)) {
    if (!existsSync(join(raiz, normalize(join(dirname(doc), destino))))) achados.push(`link quebrado: ${destino}`);
  }
  return [...new Set(achados)].map((p) => `${doc}: ${p}`);
}

const lista = docs.flatMap(problemas);
lista.forEach((p) => console.error(p));
console.log(`${docs.length} documentos conferidos, ${lista.length} problema(s).`);
process.exit(lista.length || !docs.length ? 1 : 0);
