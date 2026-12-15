import assert from 'node:assert/strict';
import { existsSync } from 'node:fs';
import test from 'node:test';
import ts from 'typescript';

// Keep the strict domain type check without depending on the retired React project.
test('v2.5.6 reference graph type-checks and retains every domain suite', () => {
  const { fileNames, options, errors } = ts.parseJsonConfigFileContent({
    compilerOptions: {
      target: 'ES2022', module: 'ESNext', moduleResolution: 'bundler', types: ['node'],
      skipLibCheck: true, noEmit: true, strict: true, noUnusedLocals: true, noUnusedParameters: true,
      noFallthroughCasesInSwitch: true, paths: { '@/*': ['./src/*'] },
    },
    include: ['vitest.config.ts', 'src/domain/**/*.ts'],
  }, ts.sys, process.cwd());
  const program = ts.createProgram(fileNames, options);
  const diagnostics = [...errors, ...ts.getPreEmitDiagnostics(program)];
  assert.equal(diagnostics.length, 0, ts.formatDiagnostics(diagnostics, ts.createCompilerHost(options)));
  for (const suite of [
    'backup', 'calendar-date', 'categories', 'csv', 'dashboard-period', 'id', 'ledger', 'notification',
    'period', 'subscription', 'subscription-storage', 'transaction-action', 'transaction-validation', 'voice-parser',
  ]) assert.ok(program.getSourceFile(`src/domain/${suite}.test.ts`), `Missing ${suite} reference`);
  for (const adapter of ['notifications', 'export-file']) {
    assert.ok(existsSync(`src/platform/${adapter}.test.ts`), `Missing ${adapter} reference`);
  }
});
