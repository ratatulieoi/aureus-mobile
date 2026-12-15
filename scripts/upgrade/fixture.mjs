import assert from 'node:assert/strict';
import { registerHooks } from 'node:module';
import { pathToFileURL } from 'node:url';
import fixture from './fixture.json' with { type: 'json' };

// Resolve the legacy Vite alias against the checkout under test, not this script's directory.
registerHooks({
  resolve(id, context, next) {
    if (id.startsWith('@/domain/')) id = pathToFileURL(`src/${id.slice(2)}.ts`).href;
    return next(id, context);
  },
});
const { emptyLedgerSnapshot, hydrateLedger, persistLedger } = await import(pathToFileURL('src/domain/ledger.ts'));

function encode(snapshot) {
  const values = {};
  persistLedger({ setItem: (key, value) => { values[key] = value; } }, snapshot);
  const hydrated = hydrateLedger({ getItem: key => values[key] ?? null });
  assert.deepEqual(hydrated, { snapshot, source: 'v6', canPersist: true });
  return values;
}

const { ledger, theme, transactionTableFilter } = fixture;
const { version, ...snapshot } = ledger;
assert.equal(version, 6);
const expected = { ...encode(snapshot), theme, transactionTableFilter };
assert.deepEqual(expected, {
  aureusLedgerV6: JSON.stringify(ledger),
  transactions: JSON.stringify(ledger.transactions),
  subscriptions: JSON.stringify(ledger.subscriptions),
  theme: 'dark',
  transactionTableFilter: 'expense',
});
assert.equal(snapshot.transactions.length, 4);
assert.equal(snapshot.subscriptions.length, 2);
assert.equal(snapshot.notifications.length, 2);
assert.equal(snapshot.notificationPreferences.enabled, true);
const balance = snapshot.transactions.reduce((sum, tx) => sum + (tx.type === 'income' ? tx.amount : -tx.amount), 0);
assert.equal(balance, 4_320_917_765);

if (process.argv[2] === '--asset') {
  process.stdout.write(JSON.stringify({ initial: encode(emptyLedgerSnapshot()), expected }));
} else {
  console.log('Legacy v6 fixture passed the write and hydration checks.');
}
