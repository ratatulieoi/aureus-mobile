import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import test from 'node:test';
import { deriveVersion } from '../derive-version.mjs';
import { publish, releaseFiles } from './publish.mjs';

const apk = Buffer.from('signed test artifact');
const digest = (bytes) => createHash('sha256').update(bytes).digest('hex');
const env = {
  GITHUB_EVENT_NAME: 'push', GITHUB_REF: 'refs/heads/main', GITHUB_REPOSITORY: 'ratatulieoi/aureus-mobile',
  GITHUB_SHA: 'a'.repeat(40), GITHUB_RUN_ID: '321', GITHUB_RUN_NUMBER: '2', SIGNED_SHA256: digest(apk),
  VERSION_NAME: deriveVersion('2').versionName, VERSION_CODE: '2005062',
};
const candidate = releaseFiles(apk, env);

test('update.json contains only the native updater contract and matches the signed bytes', () => {
  const { tag, versionName } = candidate;
  assert.deepEqual([...candidate.files.keys()], ['aureus.apk', 'update.json']);
  const update = JSON.parse(candidate.files.get('update.json'));
  assert.deepEqual(update, {
    schemaVersion: 1, packageName: 'com.aureus.moneytracking', versionName, versionCode: 2_005_062,
    tag, sha256: digest(apk), sizeBytes: apk.length, notes: update.notes,
  });
  assert.match(update.notes, /pembaruan/i);
  assert.ok(candidate.body.includes(env.GITHUB_SHA) && candidate.body.includes('/actions/runs/321'));
});

test('reject tampered bytes and untrusted origins before publication', () => {
  assert.throws(() => releaseFiles(Buffer.from('replaced'), env), /APK changed/);
  assert.throws(() => releaseFiles(apk, { ...env, VERSION_CODE: '2005061' }), /Unexpected signed versionCode/);
  for (const change of [{ GITHUB_REPOSITORY: 'fork/aureus-mobile' }, { GITHUB_REF: 'refs/tags/v0.1.0' }, { GITHUB_EVENT_NAME: 'pull_request' }]) {
    assert.throws(() => releaseFiles(apk, { ...env, ...change }));
  }
});

// Keep the fake API in memory. A failed check must not make a public release.
const previous = {
  tag_name: 'v0.1.0-2005060', draft: false, prerelease: false,
  assets: [{ name: 'aureus.apk', state: 'uploaded', digest: `sha256:${digest('previous')}` }],
};
const testedBaseline = `${previous.tag_name}@${previous.assets[0].digest}`;
function fixture() {
  const state = { history: [previous], head: candidate.commit, tag: null, writes: [] };
  state.api = async (path, method = 'GET', data) => {
    if (method !== 'GET') state.writes.push(`${method} ${path}`);
    if (path === '/git/ref/heads/main') return { object: { sha: state.head } };
    if (path === `/git/ref/tags/${candidate.tag}`) return state.tag;
    if (path === '/releases?per_page=100&page=1') return state.history;
    if (path === '/releases/latest') return state.release;
    if (path === '/releases' && method === 'POST') {
      assert.equal(data.draft, true);
      state.release = { ...data, id: 1, assets: [] };
      state.history.push(state.release);
      return state.release;
    }
    if (path.startsWith('/releases/1/assets?name=') && method === 'POST') {
      const name = path.split('=')[1];
      assert.deepEqual(data, candidate.files.get(name));
      state.release.assets.push({ name, state: 'uploaded', digest: `sha256:${digest(data)}`, size: data.length });
      state.afterUpload?.(state);
      return;
    }
    assert.equal(path, '/releases/1');
    if (method === 'PATCH') {
      assert.equal(data.make_latest, 'true');
      assert.equal(data.draft, false);
      assert.equal(state.release.assets.length, 2);
      state.tag = { object: { type: 'commit', sha: data.target_commitish } };
      Object.assign(state.release, data);
    }
    return state.release;
  };
  return state;
}

test('resume a matching draft, publish once, and make a successful retry read-only', async () => {
  const state = fixture();
  state.afterUpload = () => { throw new Error('lost response'); };
  await assert.rejects(publish(state.api, candidate, testedBaseline), /lost response/);
  delete state.afterUpload;
  await publish(state.api, candidate, testedBaseline);
  await publish(state.api, candidate, testedBaseline);
  assert.deepEqual(state.writes, [
    'POST /releases', 'POST /releases/1/assets?name=aureus.apk',
    'POST /releases/1/assets?name=update.json', 'PATCH /releases/1',
  ]);
  state.release.assets[0].digest = 'sha256:replaced';
  await assert.rejects(publish(state.api, candidate, testedBaseline), /digest mismatch/);
  assert.equal(state.writes.length, 4);
});

test('an occupied tag, unknown history, or equal or higher code is never overwritten', async () => {
  for (const tag of ['v9.9.9-2005062', 'v0.1.1-2005063', 'v0.1.1', candidate.tag]) {
    const state = fixture();
    state.history.push({ tag_name: tag, draft: false, prerelease: false, target_commitish: 'b'.repeat(40) });
    await assert.rejects(publish(state.api, candidate, testedBaseline), /higher code|Unrecognized|different commit/);
    assert.deepEqual(state.writes, []);
  }
  const state = fixture();
  state.tag = { object: { sha: candidate.commit } };
  await assert.rejects(publish(state.api, candidate, testedBaseline), /existing tag/);
  assert.deepEqual(state.writes, []);
});

test('if main changes, a tag appears, or an upload changes, leave the release private', async () => {
  for (const change of [
    (state) => { state.head = 'b'.repeat(40); },
    (state) => { state.tag = { object: { sha: 'b'.repeat(40) } }; },
    (state) => { state.release.assets[0].digest = 'sha256:tampered'; },
  ]) {
    const state = fixture();
    state.afterUpload = change;
    await assert.rejects(publish(state.api, candidate, testedBaseline), /newer commit|Tag created|digest mismatch/);
    assert.equal(state.release.draft, true);
  }
});
