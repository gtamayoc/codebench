import { svelte } from '@sveltejs/vite-plugin-svelte';
import { defineConfig } from 'vitest/config';

export default defineConfig({
  root: 'ui',
  plugins: [svelte()],
  // La caché queda junto a las dependencias, no dentro de ui/.
  cacheDir: '../node_modules/.vite',
  clearScreen: false,
  // Las fuentes y la ayuda están en la raíz del repositorio.
  server: { port: 1420, strictPort: true, fs: { allow: ['../..'] } },
  build: { outDir: '../dist', emptyOutDir: true, target: 'es2022' },
  // Vitest debe resolver las entradas de navegador de Svelte.
  resolve: process.env.VITEST ? { conditions: ['browser'] } : undefined,
  test: { environment: 'jsdom', include: ['src/**/*.test.ts'], setupFiles: ['src/test-setup.ts'] },
});
