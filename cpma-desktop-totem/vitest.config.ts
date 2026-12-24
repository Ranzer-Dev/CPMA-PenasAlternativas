import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';
import { existsSync } from 'node:fs';
import { dirname, join } from 'node:path';

/** Pasta contracts/ da raiz do repositorio: sobe a partir daqui (vale tambem na copia do mutator). */
function pastaDosContratos(dir: string): string {
  const candidata = join(dir, 'contracts');
  if (existsSync(candidata) || dirname(dir) === dir) return candidata;
  return pastaDosContratos(dirname(dir));
}

// As telas rodam em Sao Paulo: as datas sao testadas nesse fuso, seja qual for o da maquina.
process.env.TZ = 'America/Sao_Paulo';

export default defineConfig({
  plugins: [react()],
  // o mutator roda os testes numa copia feita de links simbolicos: sem isto o Vite
  // segue o link ate o projeto original e nao acha os arquivos da copia
  resolve: { preserveSymlinks: true, alias: { '@contracts': pastaDosContratos(__dirname) } },
  test: {
    environment: 'jsdom',
    include: ['src-web/**/*.test.{ts,tsx}', 'electron/**/*.test.ts'],
    restoreMocks: true,
    unstubGlobals: true,
    coverage: {
      provider: 'v8',
      include: ['src-web/**/*.{ts,tsx}'],
      exclude: ['src-web/**/*.test.{ts,tsx}', 'src-web/main.tsx'],
      reporter: ['text-summary', 'lcov'],
    },
  },
});
