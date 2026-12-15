import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { defineConfig } from 'vitest/config';

const rootDirectory = path.dirname(fileURLToPath(import.meta.url));

export default defineConfig({
  resolve: {
    alias: {
      '@': path.resolve(rootDirectory, 'src'),
    },
  },
  // Only the v2.5.6 adapter tests refer to these plugins. vi.mock owns all I/O.
  plugins: [{
    name: 'legacy-reference-mocks',
    enforce: 'pre',
    resolveId(id) {
      if (['@capacitor/core', '@capacitor/local-notifications', '@capacitor/filesystem'].includes(id)) {
        return `\0${id}`;
      }
    },
    load(id) {
      // The export test uses importOriginal for these two enum values.
      if (id === '\0@capacitor/filesystem') {
        return `export const Directory = { Cache: 'CACHE' }, Encoding = { UTF8: 'utf8' };`;
      }
    },
  }],
  test: {
    environment: 'node',
    env: {
      TZ: 'Asia/Jakarta',
    },
    include: ['src/domain/**/*.test.ts', 'src/platform/{notifications,export-file}.test.ts'],
    clearMocks: true,
    restoreMocks: true,
  },
});
