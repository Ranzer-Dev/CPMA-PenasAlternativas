// B94: o launcher roda o .bat em pasta com espaco e repassa a falha do filho, inclusive morte por sinal.
// No Linux o "start_admin.bat" de teste e um script de shell; o caminho e o codigo de saida sao o que se prova.
const { test } = require('node:test');
const assert = require('node:assert');
const { spawnSync } = require('node:child_process');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const naoWindows = { skip: process.platform === 'win32' && 'o .bat falso e um script de shell' };

function rodar(pasta, corpoDoBat) {
  const raiz = path.join(fs.mkdtempSync(path.join(os.tmpdir(), 'launcher-')), pasta);
  fs.mkdirSync(path.join(raiz, 'scripts'), { recursive: true });
  fs.copyFileSync(path.join(__dirname, 'launcher.js'), path.join(raiz, 'scripts', 'launcher.js'));
  fs.writeFileSync(path.join(raiz, 'start_admin.bat'), `#!/bin/sh\n${corpoDoBat}\n`, { mode: 0o755 });
  const r = spawnSync(process.execPath, [path.join(raiz, 'scripts', 'launcher.js'), 'admin'], { encoding: 'utf8' });
  fs.rmSync(path.dirname(raiz), { recursive: true, force: true });
  return r;
}

test('pasta com espaco no nome roda o script', naoWindows, () => {
  const r = rodar('Joao Silva', 'echo RODOU');
  assert.match(r.stdout, /RODOU/, r.stderr);
  assert.strictEqual(r.status, 0);
});

test('codigo de saida do script e repassado', naoWindows, () => {
  assert.strictEqual(rodar('JoaoSilva', 'exit 3').status, 3);
});

test('filho morto por sinal e falha, nao sucesso', naoWindows, () => {
  // o pai do script e o shell que o launcher abriu (shell: true): mata-lo faz o filho direto sair por sinal
  const r = rodar('JoaoSilva', 'kill -9 $PPID');
  assert.strictEqual(r.signal, null, 'quem morre e o filho, nao o launcher');
  assert.notStrictEqual(r.status, 0);
});

test('alvo desconhecido e falha', () => {
  const r = spawnSync(process.execPath, [path.join(__dirname, 'launcher.js'), 'outro'], { encoding: 'utf8' });
  assert.strictEqual(r.status, 1);
});
