#!/usr/bin/env node
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { deriveVersion, MAX_VERSION_CODE, FIRST_NATIVE_CODE } from '../derive-version.mjs';

const repository = 'ratatulieoi/aureus-mobile';
const firstPublishedAt = Date.parse('2026-12-15T13:45:06Z'); // Aureus 0.1.0
const sha256 = (data) => createHash('sha256').update(data).digest('hex');

export function releaseFiles(apk, env) {
  assert.equal(env.GITHUB_REPOSITORY, repository);
  assert.equal(env.GITHUB_EVENT_NAME, 'push');
  assert.equal(env.GITHUB_REF, 'refs/heads/main');
  assert.match(env.GITHUB_SHA, /^[0-9a-f]{40}$/);
  assert.match(env.GITHUB_RUN_ID, /^[1-9]\d*$/);
  assert.ok(apk.length > 0 && apk.length <= 256 * 1024 * 1024, 'Invalid APK size');
  assert.equal(sha256(apk), env.SIGNED_SHA256, 'APK changed after signature verification');
  const version = deriveVersion(env.GITHUB_RUN_NUMBER);
  assert.equal(env.VERSION_NAME, version.versionName, 'Unexpected signed versionName');
  assert.equal(env.VERSION_CODE, String(version.versionCode), 'Unexpected signed versionCode');
  const update = {
    schemaVersion: 1,
    packageName: 'com.aureus.moneytracking',
    ...version,
    sha256: env.SIGNED_SHA256,
    sizeBytes: apk.length,
    notes: version.versionName === '0.1.4'
      ? [
          'Pembaruan Aureus 0.1.4',
          '• Ketuk matahari atau bulan di Beranda untuk mengganti tema. Aktifkan Tema otomatis di Pengaturan agar tampilan beralih ke terang pukul 05.00 dan gelap pukul 17.00.',
          '• Di Penyimpanan lokal, periksa lokasi folder, waktu penyimpanan terakhir, dan jumlah transaksi dalam cadangan.',
          '• Untuk memulihkan data, ketuk Pulihkan data dan pilih Data.aureus. Pemulihan mengganti semua data di aplikasi.',
          '• Bagikan jumlah hari beruntun dari kalender tanpa menampilkan saldo atau rincian transaksi.',
          '• Aureus menandai kolom kategori jika Anda lupa memilihnya saat mencatat transaksi.',
          '• Jadwal pengingat khusus dihapus. Ketuk lonceng di Langganan untuk mengatur pengingat dua hari sebelum jatuh tempo.',
        ].join('\n')
      : `Aureus ${version.versionName} tersedia. Pasang pembaruan untuk mendapatkan perbaikan terbaru.`,
  };
  const run = `https://github.com/${repository}/actions/runs/${env.GITHUB_RUN_ID}`;
  const body = `${update.notes}\n\nCommit: ${env.GITHUB_SHA}\n\nBuild: ${run}\n\nSHA-256: \`${update.sha256}\``;
  return {
    ...version, body, commit: env.GITHUB_SHA,
    files: new Map([['aureus.apk', apk], ['update.json', Buffer.from(`${JSON.stringify(update)}\n`)]]),
  };
}

function checkRelease(release, candidate, complete) {
  assert.equal(release.tag_name, candidate.tag);
  assert.equal(release.prerelease, false);
  assert.equal(release.target_commitish, candidate.commit, 'Release targets a different commit');
  assert.equal(release.body.replaceAll('\r\n', '\n'), candidate.body, 'Release provenance mismatch');
  const remaining = new Map(candidate.files);
  for (const asset of release.assets) {
    const data = remaining.get(asset.name);
    assert.ok(data, 'Unexpected or duplicate release asset');
    assert.equal(asset.state, 'uploaded');
    assert.equal(asset.size, data.length, 'Release asset size mismatch');
    assert.equal(asset.digest, `sha256:${sha256(data)}`, 'Release asset digest mismatch');
    remaining.delete(asset.name);
  }
  if (complete) assert.equal(remaining.size, 0, 'Incomplete release assets');
  return remaining;
}

export async function checkHistory(api, candidate) {
  let existing, previous;
  const codes = new Set();
  for (let page = 1; ; page++) {
    const releases = await api(`/releases?per_page=100&page=${page}`);
    assert.ok(Array.isArray(releases), 'Missing release history');
    for (const release of releases) {
      const tag = release.tag_name;
      if (tag === candidate.tag) {
        assert.ok(!existing, 'Duplicate release tag');
        existing = release;
      } else if (!release.draft) {
        if (Date.parse(release.published_at) < firstPublishedAt && /^v\d+\.\d+\.\d+$/.test(tag)) continue;
        const code = Number(/^v(?!0\.0\.)(?:0|[1-9]\d*)\.(?:0|[1-9]\d*)\.(?:0|[1-9]\d*)-([1-9]\d*)$/.exec(tag)?.[1]);
        assert.ok(Number.isInteger(code) && code >= FIRST_NATIVE_CODE && code <= MAX_VERSION_CODE, 'Unrecognized public release code');
        assert.ok(code < candidate.versionCode, 'A public release already uses this or a higher code');
        assert.ok(!codes.has(code), 'Duplicate public release code');
        codes.add(code);
        if (!previous || code > previous.code) previous = { code, release };
      }
    }
    if (releases.length < 100) break;
  }
  if (existing && !existing.draft) checkRelease(existing, candidate, true);
  assert.ok(previous, 'Missing public native release for the signed upgrade');
  return { existing, previous };
}

export function baseline(previous) {
  const { release } = previous;
  assert.equal(release.prerelease, false);
  const apks = release.assets.filter((asset) => asset.name === 'aureus.apk');
  assert.equal(apks.length, 1);
  assert.equal(apks[0].state, 'uploaded');
  assert.match(apks[0].digest, /^sha256:[0-9a-f]{64}$/);
  return `${release.tag_name}@${apks[0].digest}`;
}

export async function publish(api, candidate, testedBaseline) {
  const tagPath = `/git/ref/tags/${candidate.tag}`;
  const currentMain = async () => {
    const head = await api('/git/ref/heads/main');
    assert.equal(head.object.sha, candidate.commit, 'A newer commit is on main');
  };
  const verifyPublished = async (release) => {
    assert.equal(release.draft, false);
    checkRelease(release, candidate, true);
    const ref = await api(tagPath);
    assert.equal(ref.object.type, 'commit');
    assert.equal(ref.object.sha, candidate.commit, 'Tag targets a different commit');
    assert.equal((await api('/releases/latest')).id, release.id, 'GitHub latest does not point to the verified release');
  };

  await currentMain();
  const { existing, previous } = await checkHistory(api, candidate);
  assert.equal(baseline(previous), testedBaseline, 'Previous release changed since the upgrade test');
  let release = existing;
  if (release && !release.draft) return verifyPublished(release);
  assert.equal(await api(tagPath), null, 'Refusing to reuse an existing tag');
  const metadata = {
    tag_name: candidate.tag, target_commitish: candidate.commit,
    name: `Aureus ${candidate.versionName} · ${candidate.versionCode}`,
    body: candidate.body, prerelease: false,
  };
  release ??= await api('/releases', 'POST', { ...metadata, draft: true });
  assert.equal(release.draft, true);
  const path = `/releases/${release.id}`;
  for (const [name, bytes] of checkRelease(release, candidate, false)) {
    await api(`${path}/assets?name=${name}`, 'POST', bytes);
  }

  // Re-read the server's hashes, tag and branch after both uploads. Never replace public assets.
  const draft = await api(path);
  assert.equal(draft.draft, true);
  checkRelease(draft, candidate, true);
  assert.equal(await api(tagPath), null, 'Tag created during upload');
  await currentMain();
  const published = await api(path, 'PATCH', { ...metadata, draft: false, make_latest: 'true' });
  await verifyPublished(published);
}

export async function github(path, method = 'GET', data) {
  const upload = Buffer.isBuffer(data);
  const host = upload ? 'uploads.github.com' : 'api.github.com';
  const response = await fetch(`https://${host}/repos/${repository}${path}`, {
    method, redirect: 'error', signal: AbortSignal.timeout(90_000),
    headers: {
      ...(process.env.GH_TOKEN && { Authorization: `Bearer ${process.env.GH_TOKEN}` }),
      Accept: 'application/vnd.github+json',
      'X-GitHub-Api-Version': '2022-11-28',
      'Content-Type': upload && path.endsWith('.apk') ? 'application/vnd.android.package-archive' : 'application/json',
    },
    body: upload ? data : JSON.stringify(data),
  });
  if (response.status === 404 && method === 'GET' && path.startsWith('/git/ref/tags/')) return null;
  assert.ok(response.ok, `GitHub ${method} ${path} returned ${response.status}`);
  return response.json();
}

if (import.meta.main) {
  assert.ok(process.env.GH_TOKEN, 'Missing publication token');
  const apk = readFileSync(`${process.env.RUNNER_TEMP}/signed/aureus.apk`);
  const candidate = releaseFiles(apk, process.env);
  assert.ok(process.env.TESTED_BASELINE, 'Missing signed upgrade evidence');
  await publish(github, candidate, process.env.TESTED_BASELINE);
  console.log(`Verified https://github.com/${repository}/releases/tag/${candidate.tag}`);
}
