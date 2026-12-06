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
  test: {
    environment: 'node',
    env: {
      TZ: 'Asia/Jakarta',
    },
    include: [
      'src/domain/transaction-validation.test.ts',
      'src/domain/calendar-date.test.ts',
      'src/domain/categories.test.ts',
      'src/domain/dashboard-period.test.ts',
      'src/domain/ledger.test.ts',
      'src/domain/backup.test.ts',
      'src/domain/subscription.test.ts',
      'src/domain/notification.test.ts',
      'src/domain/voice-parser.test.ts',
    ],
    clearMocks: true,
    restoreMocks: true,
  },
});
