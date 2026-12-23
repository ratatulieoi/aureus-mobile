#!/usr/bin/env node
// node scripts/render-bencho-sounds.mjs /path/to/bencho/sounds/sounds.ts [output-dir]
// Offline only. Rendered with Node 22.22.3, Chromium 159.0.8154.112 and FFmpeg 9.1.
// Bencho (MIT), revision 53e336cf19234bfd145efec7172b885182e14640. See also its
// THIRD_PARTY.md for Plop, rebuilt by Bencho from Daniel Belyi's cuelume (MIT).
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { mkdirSync, mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { stripTypeScriptTypes } from 'node:module';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const [, , input, output = join(import.meta.dirname, '../android/app/src/main/res/raw')] = process.argv;
assert(input, 'Pass the pinned Bencho sounds.ts as the first argument');
const source = readFileSync(input, 'utf8');
assert.equal(createHash('sha256').update(source).digest('hex'),
  '73cd49b7633c124a4438fb355a4161ab1eecb4b0fbbfc799624a7356aa6af44f', 'Unexpected sounds.ts revision');

// Post-render dB, not schedule() volume: changing note gain changes the exponential envelopes.
// Measured as dual mono with at least 400 ms of audio (pad the meter input, not the files).
const gains = {
  plop: 17.9, glide: 8.7, hush: 18.5, tick: 10.2, // ~-29 LUFS, Plop trimmed for 7 dB headroom
  wisp: 17.3, glint: 14.9,                       // -35 and -30 LUFS
  perk: 10.2, toss: 28.1, paid: 12.8,           // -26, -26 and -23 LUFS
};

// This function runs only inside a disposable Chromium data URL with the upstream module.
async function render(name) {
  let seed = 42;
  Math.random = () => (seed = (Math.imul(1664525, seed) + 1013904223) >>> 0) / 2 ** 32;
  const notes = SOUNDS[name];
  const endMs = Math.max(...notes.map(n => (n.at ?? 0) + n.ms));
  const context = new OfflineAudioContext(1, (endMs + 20) * 48, 48000);
  schedule(context, notes, 0);
  const buffer = await context.startRendering();
  return new Uint8Array(buffer.getChannelData(0).buffer).toBase64();
}

const names = Object.keys(gains);
const html = `<body><script type="module">
${stripTypeScriptTypes(source)}
${render}
const samples = await Promise.all(${JSON.stringify(names)}.map(render));
document.body.textContent = JSON.stringify(samples);
</script>`;
const profile = mkdtempSync(join(tmpdir(), 'bencho-'));
try {
  const dom = execFileSync('chromium', [
    '--headless', '--disable-background-networking', '--no-first-run', `--user-data-dir=${profile}`,
    '--dump-dom', '--virtual-time-budget=10000', `data:text/html;base64,${Buffer.from(html).toString('base64')}`,
  ], { encoding: 'utf8', timeout: 30000 });
  const samples = JSON.parse(dom.match(/<body>(\[.*\])<\/body>/)?.[1] ?? 'null');
  assert.equal(samples?.length, names.length, 'Chromium did not finish rendering the cues');
  mkdirSync(output, { recursive: true });
  for (const [i, name] of names.entries()) {
    const pcm = Buffer.from(samples[i], 'base64');
    // Fade only the 20 ms stop guard after the final note reaches its nonzero gain floor.
    const fade = `afade=t=out:ss=${pcm.length / 4 - 960}:ns=959`;
    execFileSync('ffmpeg', [
      '-v', 'error', '-f', 'f32le', '-ar', '48000', '-ac', '1', '-i', 'pipe:0',
      '-af', `volume=${gains[name]}dB,${fade}`, '-bitexact', '-c:a', 'pcm_s16le', '-y', join(output, `bencho_${name}.wav`),
    ], { input: pcm });
  }
} finally {
  rmSync(profile, { recursive: true, force: true });
}
