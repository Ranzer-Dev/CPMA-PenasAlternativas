const { spawn } = require('child_process');
const path = require('path');

const target = process.argv[2] || 'admin';
const rootDir = path.resolve(__dirname, '..');

let cmd;
if (target === 'admin') {
    cmd = path.join(rootDir, 'start_admin.bat');
} else if (target === 'totem') {
    cmd = path.join(rootDir, 'start_totem.bat');
} else if (target === 'test') {
    cmd = path.join(rootDir, 'test_all.bat');
} else {
    console.error(`Alvo desconhecido: ${target}. Use: admin, totem ou test.`);
    process.exit(1);
}

// Com shell: true o caminho vira texto de linha de comando: sem aspas, uma pasta com espaco
// ("C:\\Users\\Joao Silva\\...") quebra no primeiro espaco (B94). O .bat precisa do shell no Windows.
const child = spawn(`"${cmd}"`, [], {
    stdio: 'inherit',
    cwd: rootDir,
    shell: true
});

child.on('error', (err) => {
    console.error(`Nao foi possivel iniciar ${cmd}: ${err.message}`);
    process.exit(1);
});

// Filho encerrado por sinal sai com code null: isso e falha, nao sucesso (B94).
child.on('exit', (code, signal) => {
    if (signal) console.error(`${path.basename(cmd)} foi encerrado por ${signal}.`);
    process.exit(code ?? 1);
});
