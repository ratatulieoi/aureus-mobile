#!/usr/bin/env node
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

export const MAX_VERSION_CODE = 2_100_000_000;
export const VERSION_OFFSET = 2_005_007; // Reserve the first code after v2.5.6 for local builds.

export function deriveVersion(runNumber, properties = readFileSync(new URL('../android/gradle.properties', import.meta.url), 'utf8')) {
  assert.match(runNumber, /^[1-9]\d*$/, 'Expected a positive GITHUB_RUN_NUMBER');
  const versionCode = VERSION_OFFSET + Number(runNumber);
  assert.ok(Number.isSafeInteger(versionCode) && versionCode <= MAX_VERSION_CODE, 'Android versionCode limit exceeded');

  const entries = properties.split(/\r?\n/).filter((line) => /^\s*AUREUS_VERSION_NAME\b/.test(line));
  assert.equal(entries.length, 1, 'Set AUREUS_VERSION_NAME once in android/gradle.properties');
  const versionName = entries[0].match(/^AUREUS_VERSION_NAME=((?:0|[1-9]\d*)\.(?:0|[1-9]\d*)\.(?:0|[1-9]\d*))$/)?.[1];
  assert.ok(versionName && versionName.length <= 64, 'Expected a numeric MAJOR.MINOR.PATCH display version of at most 64 characters');
  return { versionName, versionCode, tag: `v${versionName}-${versionCode}` };
}

if (import.meta.main) {
  const { versionName, versionCode, tag } = deriveVersion(process.env.GITHUB_RUN_NUMBER);
  console.log(`version_name=${versionName}\nversion_code=${versionCode}\ntag=${tag}`);
}
