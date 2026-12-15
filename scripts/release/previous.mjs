import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { readFileSync, writeFileSync } from 'node:fs';
import { baseline, checkHistory, github, releaseFiles } from './publish.mjs';

const candidate = releaseFiles(readFileSync(process.argv[2]), process.env);
const { existing, previous, legacy } = await checkHistory(github, candidate);
assert.equal(legacy?.id, 383839462, 'Missing public v2.5.6 baseline');
const expected = existing ?? previous?.release ?? legacy;
const latest = await github('/releases/latest');
assert.equal(latest.id, expected.id, 'Latest release disagrees with published history');
assert.equal(latest.tag_name, expected.tag_name);
assert.equal(latest.draft, false);
assert.equal(latest.prerelease, false);
const identity = baseline(previous);
if (previous) {
  const { release, code } = previous;
  const tag = release.tag_name;
  const version = tag.slice(1, tag.lastIndexOf('-'));
  const url = `https://github.com/ratatulieoi/aureus-mobile/releases/download/${tag}/`;
  const assets = new Map();
  for (const [name, limit] of [['update.json', 16384], ['aureus.apk', 256 * 1024 * 1024]]) {
    const matches = release.assets.filter((asset) => asset.name === name);
    assert.equal(matches.length, 1);
    const [asset] = matches;
    assert.equal(asset.state, 'uploaded');
    assert.ok(asset.size > 0 && asset.size <= limit);
    assert.equal(asset.browser_download_url, url + name);
    const response = await fetch(url + name, { signal: AbortSignal.timeout(90_000) });
    assert.ok(response.ok && response.url.startsWith('https://'), `Cannot download ${name}`);
    const bytes = Buffer.from(await response.arrayBuffer());
    assert.equal(bytes.length, asset.size);
    assert.equal(`sha256:${createHash('sha256').update(bytes).digest('hex')}`, asset.digest);
    assets.set(name, bytes);
  }
  const update = JSON.parse(assets.get('update.json'));
  assert.equal(update.schemaVersion, 1);
  assert.equal(update.packageName, 'com.aureus.moneytracking');
  assert.equal(update.tag, tag);
  assert.equal(update.versionName, version);
  assert.equal(update.versionCode, code);
  assert.equal(update.sizeBytes, assets.get('aureus.apk').length);
  assert.equal(`${tag}@sha256:${update.sha256}`, identity);
  writeFileSync(process.argv[3], assets.get('aureus.apk'), { flag: 'wx' });
}
console.log(identity);
