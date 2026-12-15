#!/usr/bin/env node
import assert from 'node:assert/strict';
import { readFile, readdir } from 'node:fs/promises';
import YAML from 'yaml';

const read = (file) => readFile(new URL(`../${file}`, import.meta.url), 'utf8');
const pins = new Map([
  ['actions/checkout', '11d5960a326750d5838078e36cf38b85af677262'],
  ['actions/setup-node', '49933ea5288caeca8642d1e84afbd3f7d6820020'],
  ['actions/setup-java', 'd7793b545071e98d581d3bf084a51c3213318a07'],
  ['android-actions/setup-android', '9fc6c4e9069bf8d3d10b2204b1fb8f6ef7065407'],
  ['actions/upload-artifact', 'ea165f8d65b6e75b540449e92b4886f43607fa02'],
  ['actions/download-artifact', 'd3f86a106a0bac45b974a628896c90dbdf5c8093'],
]);
const emulatorWorkflow = './.github/workflows/emulator.yml';
const readOnly = { contents: 'read' };
const signingInputs = ['KEYSTORE_BASE64', 'KEYSTORE_PASSWORD', 'KEY_ALIAS', 'KEY_PASSWORD'].map((name) => `AUREUS_ANDROID_${name}`);
const stepsUsing = (job, action) => job.steps.filter(({ uses }) => uses?.startsWith(`${action}@`));
const runs = (job) => job.steps.filter((step) => step.run && step.if === undefined).map(({ run }) => run.replace(/^\s*#.*$/gm, '')).join('\n');
const needs = (job, expected) => assert.deepEqual([job.needs].flat().sort(), expected.sort(), `Required gates: ${expected.join(', ')}`);
const condition = (job) => job.if?.trim().replace(/^\$\{\{|\}\}$/g, '').split('&&').map((part) => part.trim()).sort();

async function workflow(name) {
  const document = YAML.parseDocument(await read(`.github/workflows/${name}`));
  assert.deepEqual(document.errors, [], `${name} must parse as YAML`);
  const config = document.toJS();
  assert.deepEqual(config.permissions, readOnly, `${name} defaults to read-only`);
  assert.doesNotMatch(JSON.stringify({ env: config.env, defaults: config.defaults }), /\bsecrets\b/, 'No workflow-level secrets');
  for (const [id, job] of Object.entries(config.jobs)) {
    const signing = name === 'android-build.yml' && id === 'sign';
    const publishing = name === 'android-build.yml' && id === 'publish';
    assert.deepEqual(job.permissions ?? config.permissions, publishing ? { contents: 'write' } : readOnly, `${id} permissions`);
    assert.ok(!job['continue-on-error'] && !job.strategy, `${id} must be a required gate`);
    if (!signing) assert.ok(!/AUREUS_ANDROID_|\bsecrets\b(?!\.GITHUB_TOKEN\b)/.test(JSON.stringify(job)), `No signing credentials in ${id}`);
    if (job.uses) {
      const capture = name === 'android-preview.yml' && id === 'capture';
      if (!capture) assert.equal(`${name}:${id}`, 'android-build.yml:emulator');
      assert.equal(job.uses, emulatorWorkflow);
      assert.equal(job.secrets, undefined);
      assert.equal(job.if, undefined);
      assert.deepEqual(job.with, capture ? { preview: '${{ inputs.preview }}' } : undefined);
      continue;
    }
    assert.equal(job['runs-on'], 'ubuntu-24.04', `${id} runner image`);
    assert.ok(Number.isInteger(job['timeout-minutes']) && job['timeout-minutes'] > 0, `${id} must have a timeout`);
    for (const [index, step] of job.steps.entries()) {
      assert.ok(!step['continue-on-error'], `${id} must fail on step errors`);
      if (step.run) {
        assert.doesNotMatch(step.run, /\bnpx\s|\bcap\s+sync\b|npm run (?:build|dev)\b/);
        if (id === 'quality') assert.doesNotMatch(step.run, /\|\|\s*(?:true|echo)|\bset \+e\b/);
      }
      if (!step.uses) continue;
      const [action] = step.uses.split('@');
      assert.ok(pins.has(action) && step.uses === `${action}@${pins.get(action)}`, `Unreviewed action pin: ${step.uses}`);
      const ref = document.getIn(['jobs', id, 'steps', index, 'uses'], true);
      assert.match(ref.comment ?? '', /^\s*v?\d/, `Missing action version comment: ${step.uses}`);
      if (action === 'actions/checkout') assert.equal(step.with?.['persist-credentials'], false);
      if (action === 'actions/upload-artifact') assert.equal(step.with?.['if-no-files-found'], 'error');
      if (action === 'actions/setup-node') assert.equal(step.with?.['node-version'], '22.22.3');
      if (action === 'actions/setup-java') {
        assert.equal(step.with?.distribution, 'temurin');
        assert.equal(String(step.with?.['java-version']), '21');
      }
      if (action === 'android-actions/setup-android') {
        assert.equal(String(step.with?.['cmdline-tools-version']), '12266719');
        for (const pkg of ['platform-tools', 'platforms;android-36', 'build-tools;36.0.0']) assert.ok(step.with.packages.split(/\s+/).includes(pkg), pkg);
      }
    }
  }
  return config;
}

const { scripts, dependencies, devDependencies } = JSON.parse(await read('package.json'));
assert.deepEqual(dependencies ?? {}, {}, 'No shipped npm dependencies');
const lock = JSON.parse(await read('package-lock.json'));
assert.deepEqual(devDependencies, lock.packages[''].devDependencies);
assert.deepEqual(Object.keys(devDependencies).sort(), ['yaml']);
assert.ok(Object.entries(lock.packages).every(([key, entry]) => !key || entry.dev), 'Only development tooling may remain');
for (const [key, value] of Object.entries({
  check: 'npm run test:policy && npm run brand:assert && npm run android:assert && npm run ci:validate',
  'test:policy': 'node --test scripts/derive-version.test.mjs scripts/release/*.test.mjs scripts/assert-*.test.mjs',
  'brand:assert': 'node scripts/assert-brand.mjs', 'android:assert': 'node scripts/assert-android.mjs', 'ci:validate': 'node scripts/validate-ci.mjs',
  'audit:prod': 'npm audit --omit=dev --audit-level=low', 'audit:all': 'npm audit --audit-level=low',
  sbom: 'npm sbom --sbom-format=cyclonedx > aureus-tooling-sbom.cdx.json',
  ci: 'npm run check && npm run audit:prod && npm run audit:all',
})) assert.equal(scripts[key], value, `Required npm gate: ${key}`);

const workflows = await readdir(new URL('../.github/workflows/', import.meta.url));
assert.deepEqual(workflows.filter((file) => /\.ya?ml$/.test(file)).sort(), ['android-build.yml', 'android-preview.yml', 'emulator.yml'], 'No alternate publication workflows');
const ci = await workflow('android-build.yml');
const device = await workflow('emulator.yml');
const preview = await workflow('android-preview.yml');
assert.deepEqual(ci.on, {
  push: {
    branches: ['**'],
    'paths-ignore': ['docs/**', 'PROJECT.md', 'behavior.md', 'liquidglasseffect-refrence.md', 'README.md', 'CHANGELOG.md', 'README', 'CHANGELOG'],
  },
}, 'Run CI on branch pushes unless all changes are documentation');
const choice = preview.on.workflow_dispatch?.inputs?.preview;
assert.deepEqual(preview.on, { workflow_dispatch: { inputs: { preview: {
  description: choice?.description, type: 'choice', required: true, default: 'quick', options: ['quick', 'full', 'review'],
} } } }, 'Only manual UI preview may select a capture mode');
const mode = device.on.workflow_call?.inputs?.preview;
assert.deepEqual(device.on, { workflow_call: { inputs: { preview: {
  description: mode?.description, type: 'string', required: false, default: 'off',
} } } }, 'Pushes must run the functional tests');
for (const config of [preview, device]) {
  assert.doesNotMatch(JSON.stringify(config), /\bsecrets\b|github\.token|AUREUS_ANDROID_|scripts\/release\/|\bapksigner\s+sign\b|\b(?:assemble|bundle)Release\b|\bgh\s+release\b/i, 'Preview cannot sign or publish');
  for (const job of Object.values(config.jobs)) assert.equal(job.environment, undefined, 'No deployment environment for previews');
}
assert.deepEqual(Object.keys(preview.jobs).sort(), ['capture', 'gallery']);
const { capture, gallery } = preview.jobs;
assert.equal(capture.uses, emulatorWorkflow);
assert.equal(capture.needs, undefined);
needs(gallery, ['capture']);
assert.equal(gallery.if, 'always()', 'Package available frames even after capture fails');
const downloads = stepsUsing(gallery, 'actions/download-artifact');
assert.equal(downloads.length, 1);
assert.equal(downloads[0].if, undefined);
assert.deepEqual(downloads[0].with, { name: 'ui-preview-frames', path: '${{ runner.temp }}/ui-preview-frames' });
const formatter = gallery.steps.find((step) => step.run?.includes('scripts/preview/gallery.py'));
assert.equal(formatter.env.CAPTURE_RESULT, '${{ needs.capture.result }}');
assert.equal(formatter.if, undefined);
assert.ok(stepsUsing(gallery, 'actions/upload-artifact').some((step) => step.if === undefined && step.with.path === formatter.env.GALLERY));
assert.deepEqual(Object.keys(ci.jobs).sort(), ['emulator', 'publish', 'quality', 'sign', 'upgrade']);
const { quality, emulator, sign, upgrade, publish } = ci.jobs;
assert.equal(quality.if, undefined);
assert.equal(quality.env.CI, 'true');
assert.equal(quality.env.TZ, 'Asia/Jakarta');
assert.equal(emulator.if, undefined);
assert.equal(emulator.uses, emulatorWorkflow);
needs(emulator, ['quality']);
needs(sign, ['quality', 'emulator']);
needs(upgrade, ['sign']);
needs(publish, ['sign', 'upgrade']);
const unsigned = stepsUsing(quality, 'actions/upload-artifact').find((step) => step.with.path.endsWith('/app-release-unsigned.apk'));
assert.ok(unsigned, 'Hand off only the tested unsigned APK');
for (const job of [unsigned, sign, upgrade, publish]) {
  assert.deepEqual(condition(job), ["github.event_name == 'push'", "github.ref == 'refs/heads/main'", "github.repository == 'ratatulieoi/aureus-mobile'", '!github.event.deleted'].sort(), 'Main-only release guard');
}
assert.ok(!ci.concurrency?.['cancel-in-progress'], 'Push builds must not cancel a pending release');
assert.equal(publish.concurrency.group, 'aureus-android-publication');
assert.equal(publish.concurrency['cancel-in-progress'], false);
assert.equal(publish.concurrency.queue, 'max');

for (const action of ['actions/checkout', 'actions/setup-node', 'actions/setup-java', 'android-actions/setup-android']) {
  assert.ok(stepsUsing(quality, action).some((step) => step.if === undefined), `Missing quality setup: ${action}`);
}
assert.equal(stepsUsing(quality, 'actions/setup-node')[0].with['cache-dependency-path'], 'package-lock.json');
const commands = runs(quality);
const lines = commands.split('\n').map((line) => line.trim());
for (const required of [
  'npm ci', 'npm run check', 'npm run audit:prod', 'npm run audit:all', 'npm run sbom',
  'before="$(sha256sum package-lock.json)"', 'npm install --package-lock-only --ignore-scripts',
  'after="$(sha256sum package-lock.json)"', 'test "$before" = "$after"',
  'node scripts/derive-version.mjs >> "$GITHUB_OUTPUT"',
]) assert.ok(lines.includes(required), `Missing unconditional gate: ${required}`);
for (const variant of ['debug', 'unsigned']) assert.ok(lines.some((line) => line.startsWith(`bash scripts/release/verify-apk.sh ${variant} `)), `Verify ${variant} APK`);
for (const variant of ['Debug', 'Release']) {
  const lower = variant.toLowerCase();
  for (const task of [`test${variant}UnitTest`, `lint${variant}`, `assemble${variant}`, `process${variant}MainManifest`]) {
    const build = quality.steps.find((step) => step.if === undefined && step['working-directory'] === 'android'
      && new RegExp(`^\\s*\\./gradlew --no-daemon .*\\b${task}\\b`, 'm').test(step.run));
    assert.ok(build, `${variant} missing ${task}`);
    for (const prop of ['VERSION_NAME', 'VERSION_CODE']) {
      assert.equal(build.env[`ORG_GRADLE_PROJECT_AUREUS_${prop}`], `\${{ steps.version.outputs.${prop.toLowerCase()} }}`);
    }
  }
  const policy = `node scripts/assert-merged-manifest.mjs android/app/build/intermediates/merged_manifests/${lower}/process${variant}Manifest/AndroidManifest.xml ${lower}`;
  assert.ok(lines.includes(policy) && commands.indexOf(policy) > commands.indexOf(`assemble${variant}`), `Inspect the generated ${lower} manifest after assembly`);
}
const debug = stepsUsing(quality, 'actions/upload-artifact').find((step) => step.with.path.includes('app-debug.apk'));
assert.ok(debug, 'Missing diagnostic APK');
assert.equal(debug.if, undefined);
assert.equal(debug.with['retention-days'], 7);
for (const item of ['app-debug.apk.sha256', 'aureus-tooling-sbom.cdx.json']) assert.ok(debug.with.path.includes(item), `Missing diagnostic artifact: ${item}`);
const verify = await read('scripts/release/verify-apk.sh');
for (const check of ['apksigner', 'verify --verbose --print-certs', 'production_signer', 'unzip -Z1', 'public/', 'html?|xhtml|[cm]?js|css|wasm|webmanifest', 'classes*.dex', 'capacitorjs|getcapacitor', 'zipalign']) {
  assert.ok(verify.includes(check), `APK verification missing: ${check}`);
}

assert.deepEqual(Object.keys(device.jobs), ['runtime']);
const { runtime } = device.jobs;
assert.equal(runtime.if, undefined, 'Emulator checks must run on every branch');
assert.equal(runtime.env.PREVIEW, '${{ inputs.preview }}');
assert.equal(runtime.defaults.run.shell, 'bash');
for (const step of runtime.steps) assert.equal(step.env?.PREVIEW, undefined, 'Do not override the selected runtime mode');
const deviceCommands = runs(runtime);
assert.match(deviceCommands, /case "\$GITHUB_EVENT_NAME:\$PREVIEW" in\s+push:off\|workflow_dispatch:quick\|workflow_dispatch:full\|workflow_dispatch:review\) ;;\s+\*\)[^\n]*exit 1 ;;/);
const gates = runtime.steps.find((step) => step.run?.includes('scripts/emulator/runtime.py'));
assert.ok(gates && gates.if === undefined, 'Functional runtime cannot be optional');
const gateLines = gates.run.replace(/\\\n\s*/g, '').trim().split('\n')
  .map((line) => line.trim().replace(/^timeout -k \d+ \d+m /, ''));
assert.deepEqual(gateLines, [
  'bash scripts/emulator/boot.sh',
  'python3 -u scripts/emulator/runtime.py 2>&1 | tee "$EVIDENCE/runtime.log"',
], 'Pushes must boot the emulator and propagate functional test failures');
const runner = await read('scripts/emulator/runtime.py');
const functional = runner.match(/^    if preview == 'off':\n([\s\S]*?)^    else:\n        preview_frames\(run, preview\)\n    if failures:\n        sys\.exit\(/m)?.[1];
assert.ok(functional, 'Only manual captures may replace functional tests with the gallery');
for (const selector of [
  'AppLaunchInstrumentedTest', 'platform.BackupFilesInstrumentedTest',
  'update.UpdaterAndroidTest', 'AureusRuntimeTest#coreFlows', 'AureusRuntimeTest#persistedInteractions', 'platform.ReminderPlatformTest',
]) assert.ok(functional.split('\n').some((line) => line.startsWith('        run(') && line.includes(`'${selector}'`)), `Missing push runtime case: ${selector}`);
const uploads = stepsUsing(runtime, 'actions/upload-artifact');
const frames = uploads.find((step) => step.with.name === 'ui-preview-frames');
assert.equal(frames.if, "always() && inputs.preview != 'off'");
assert.equal(frames.with.path, '${{ runner.temp }}/emulator-evidence/**/*.png');
const proof = uploads.find((step) => step.with.path === '${{ runner.temp }}/emulator-evidence');
assert.equal(proof.if, "always() && inputs.preview == 'off'");
assert.equal(proof.with['retention-days'], 7);

const signing = sign.steps.filter((step) => JSON.stringify(step).includes('secrets.AUREUS_ANDROID_'));
assert.equal(signing.length, 1, 'Only one isolated signing step may receive keys');
const signer = signing[0];
assert.equal(signer.if, undefined);
const refs = [...JSON.stringify(sign).matchAll(/secrets\.(AUREUS_ANDROID_\w+)/g)].map((match) => match[1]);
assert.deepEqual(refs.sort(), signingInputs.sort(), 'Four signing inputs, only in the signing step');
for (const name of signingInputs) {
  const variable = name.slice('AUREUS_ANDROID_'.length);
  assert.equal(signer.env[variable], `\${{ secrets.${name} }}`);
  assert.ok(signer.run.includes(`test -n "$${variable}"`), `Signing must fail on missing ${name}`);
}
for (const command of ['umask 077', 'mktemp', 'base64 --decode', 'apksigner', 'trap', 'rm -f', '--ks-pass env:KEYSTORE_PASSWORD', '--key-pass env:KEY_PASSWORD']) {
  assert.ok(signer.run.includes(command), `Private signing step missing ${command}`);
}
const beforeSigning = runs({ steps: sign.steps.slice(0, sign.steps.indexOf(signer)) });
for (const required of ['git/ref/heads/main', '$GITHUB_SHA', 'sha256sum', '$UNSIGNED_SHA256']) assert.ok(beforeSigning.includes(required), `Missing pre-signing check: ${required}`);
assert.ok(!/\b(?:npm|gradlew|gradle)\b/.test(JSON.stringify(sign)), 'Never install or build on the signing runner');
assert.ok(sign.steps.slice(0, sign.steps.indexOf(signer)).every((step) => !step.uses || step.uses.startsWith('actions/download-artifact@')), 'Never run checkout code before signing');
for (const [job, producer] of [[sign, 'quality'], [upgrade, 'sign'], [publish, 'sign']]) {
  const download = stepsUsing(job, 'actions/download-artifact');
  assert.ok(download.some((step) => step.if === undefined && step.with['artifact-ids'] === `\${{ needs.${producer}.outputs.artifact_id }}`), `Download ${producer} APK by immutable ID`);
  assert.ok(JSON.stringify(job).includes(`needs.${producer}.outputs.sha256`), `Check ${producer} APK digest`);
}
assert.ok(runs(sign).includes('scripts/release/verify-apk.sh signed'));
const upgradeStep = upgrade.steps.find((step) => step.id === 'upgrade');
assert.equal(upgradeStep.if, undefined);
assert.equal(upgradeStep.run, 'bash scripts/release/upgrade.sh');
assert.equal(upgrade.outputs.baseline, '${{ steps.upgrade.outputs.baseline }}');
const upgradeScript = await read('scripts/release/upgrade.sh');
assert.match(upgradeScript, /^set -euo pipefail$/m);
assert.match(upgradeScript, /^baseline=\$\(node scripts\/release\/previous\.mjs "\$signed" "\$previous"\)$/m);
assert.match(upgradeScript, /^python3 scripts\/release\/upgrade\.py "\$previous" "\$signed" "\$EVIDENCE\/upgrade"\nprintf 'baseline=/m);
const publisher = publish.steps.find((step) => step.run === 'node scripts/release/publish.mjs');
assert.equal(publisher.if, undefined);
assert.equal(publisher.env.TESTED_BASELINE, '${{ needs.upgrade.outputs.baseline }}');
console.log('Branch quality, emulator and trusted main release gates validated.');
