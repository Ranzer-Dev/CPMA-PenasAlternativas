import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  test: {
    environment: 'jsdom',
    include: ['src-web/**/*.test.{ts,tsx}'],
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
