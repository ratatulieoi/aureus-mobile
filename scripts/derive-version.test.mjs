import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import test from 'node:test';
import { deriveVersion } from './derive-version.mjs';

const properties = 'AUREUS_VERSION_NAME=0.1.0\n';

test('the first run upgrades the first native release and reruns keep the same code and tag', () => {
  const first = deriveVersion('1', properties);
  assert.deepEqual(first, { versionName: '0.1.0', versionCode: 2_005_061, tag: 'v0.1.0-2005061' });
  assert.deepEqual(deriveVersion('1', properties), first);
  assert.equal(deriveVersion('2', 'AUREUS_VERSION_NAME=0.1.1').versionCode, first.versionCode + 1);
});

test('the CLI uses the checked-in display version and ignores tag, attempt and manual inputs', () => {
  const output = execFileSync(process.execPath, ['scripts/derive-version.mjs'], {
    env: { GITHUB_RUN_NUMBER: '42', GITHUB_RUN_ATTEMPT: '3', TAG_NAME: 'v99.8.7', INPUT_VERSION_CODE: '1' },
    encoding: 'utf8',
  });
  const { versionName } = deriveVersion('42');
  assert.equal(output, `version_name=${versionName}\nversion_code=2005102\ntag=v${versionName}-2005102\n`);
});

test('only canonical positive runs within the Android limit are valid', () => {
  assert.equal(deriveVersion('2097994940', properties).versionCode, 2_100_000_000);
  for (const run of [undefined, '', '0', '-1', '01', '1.0', '1e2', '1\n', '2097994941', '99999999999999999999']) {
    assert.throws(() => deriveVersion(run, properties));
  }
});

test('a missing, ambiguous or invalid display version cannot create a tag', () => {
  for (const config of ['', properties.repeat(2), 'AUREUS_VERSION_NAME=01.0.0', 'AUREUS_VERSION_NAME=1.1.1-rc', `AUREUS_VERSION_NAME=0.1.${'1'.repeat(61)}`]) {
    assert.throws(() => deriveVersion('1', config));
  }
});
