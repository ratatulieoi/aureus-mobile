#!/usr/bin/env node
import assert from 'node:assert/strict';
import { readFile, readdir } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import YAML from 'yaml';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const workflowsDirectory = path.join(root, '.github', 'workflows');
const workflowNames = (await readdir(workflowsDirectory)).filter((name) => /\.ya?ml$/.test(name)).sort();
assert.ok(workflowNames.length >= 2, 'CI and release workflows are required');

const expectedActionPins = new Map([
  ['actions/checkout', '11d5960a326750d5838078e36cf38b85af677262'],
  ['actions/setup-node', '49933ea5288caeca8642d1e84afbd3f7d6820020'],
  ['actions/setup-java', 'd7793b545071e98d581d3bf084a51c3213318a07'],
  ['android-actions/setup-android', '9fc6c4e9069bf8d3d10b2204b1fb8f6ef7065407'],
  ['actions/upload-artifact', 'ea165f8d65b6e75b540449e92b4886f43607fa02'],
  ['actions/download-artifact', 'd3f86a106a0bac45b974a628896c90dbdf5c8093'],
  ['softprops/action-gh-release', '3bb12739c298aeb8a4eeaf626c5b8d85266b0e65'],
]);

for (const name of workflowNames) {
  const filePath = path.join(workflowsDirectory, name);
  const source = await readFile(filePath, 'utf8');
  const document = YAML.parse(source);
  assert.equal(typeof document, 'object', `${name} must parse as YAML`);
  assert.match(source, /runs-on:\s*ubuntu-24\.04/, `${name} must pin the runner image`);
  assert.match(source, /timeout-minutes:/, `${name} must set job timeouts`);
  assert.match(source, /concurrency:/, `${name} must set concurrency policy`);

  for (const match of source.matchAll(/^\s*uses:\s*([^\s#]+)(?:\s*#.*)?$/gm)) {
    const reference = match[1];
    const splitAt = reference.lastIndexOf('@');
    assert.ok(splitAt > 0, `Action reference lacks @ in ${name}: ${reference}`);
    const action = reference.slice(0, splitAt);
    const sha = reference.slice(splitAt + 1);
    assert.match(sha, /^[0-9a-f]{40}$/, `Action is not full-SHA pinned in ${name}: ${reference}`);
    assert.equal(expectedActionPins.get(action), sha, `Unreviewed action pin in ${name}: ${reference}`);
    const line = source.slice(0, match.index).split('\n').length;
    const sourceLine = source.split('\n')[line - 1];
    assert.match(sourceLine, /#\s*v?\d/, `Pinned action needs a version comment in ${name}:${line}`);
  }
}

const ci = YAML.parse(await readFile(path.join(workflowsDirectory, 'android-build.yml'), 'utf8'));
const release = YAML.parse(await readFile(path.join(workflowsDirectory, 'android-release.yml'), 'utf8'));
assert.deepEqual(Object.keys(ci.on).sort(), ['pull_request', 'push']);
assert.deepEqual(ci.on.push, { branches: ['main'] }, 'KEEP BUILD ON PUSH to main');
assert.deepEqual(Object.keys(release.on).sort(), ['push', 'workflow_dispatch']);
assert.deepEqual(release.on.push, { tags: ['v[0-9]+.[0-9]+.[0-9]+'] });
assert.equal(release.on.workflow_dispatch.inputs.version_name.required, true);
assert.equal(release.on.workflow_dispatch.inputs.version_code.required, true);
assert.equal(release.on.workflow_dispatch.inputs.version_name.type, 'string');
assert.equal(release.on.workflow_dispatch.inputs.version_code.type, 'number');
assert.deepEqual(ci.concurrency, {
  group: 'android-ci-${{ github.workflow }}-${{ github.event.pull_request.number || github.ref }}',
  'cancel-in-progress': true,
});
assert.deepEqual(release.concurrency, { group: 'android-release-${{ github.ref }}', 'cancel-in-progress': false });
assert.deepEqual(Object.keys(ci.jobs), ['validate']);
assert.deepEqual(Object.keys(release.jobs).sort(), ['github-release', 'validate']);

for (const [name, workflow] of [['CI', ci], ['release', release]]) {
  assert.deepEqual(workflow.permissions, { contents: 'read' }, `${name} defaults to read-only`);
  const job = workflow.jobs.validate;
  assert.equal(job['runs-on'], 'ubuntu-24.04');
  assert.equal(job['timeout-minutes'], 35);
  assert.deepEqual(job.env, { CI: 'true', TZ: 'Asia/Jakarta' });
  assert.equal(job.if, undefined, `${name} build must not be skipped`);
  assert.equal(job['continue-on-error'], undefined);
  assert.equal(job.permissions, undefined, 'Build must inherit read-only permissions');
  assert.equal(job.strategy, undefined, 'No matrix may bypass the required native variants');
  const steps = job.steps;
  for (const step of steps.filter((entry) => entry.run)) {
    assert.equal(step.if, undefined, 'Build gates must run for every trigger');
    assert.equal(step['continue-on-error'], undefined);
    assert.doesNotMatch(step.run, /\|\|\s*(?:true|echo)|continue-on-error|cap\s+sync|npm run (?:build|dev|typecheck)|npx\s/);
  }
  const actionStep = (action) => steps.find((step) => step.uses?.startsWith(`${action}@`));
  assert.equal(actionStep('actions/checkout').with['persist-credentials'], false);
  assert.equal(actionStep('actions/setup-node').with['node-version'], '22.22.3');
  assert.equal(actionStep('actions/setup-node').with['cache-dependency-path'], 'package-lock.json');
  assert.equal(actionStep('actions/setup-java').with.distribution, 'temurin');
  assert.equal(actionStep('actions/setup-java').with['java-version'], '21');
  assert.equal(actionStep('android-actions/setup-android').with['cmdline-tools-version'], '12266719');
  assert.equal(actionStep('android-actions/setup-android').with.packages, 'platform-tools platforms;android-36 build-tools;36.0.0');
  for (const required of ['npm ci', 'npm run check', 'npm run audit:prod', 'npm run audit:all', 'npm install --package-lock-only --ignore-scripts', 'test "$before" = "$after"']) {
    assert.ok(steps.some((step) => step.run?.includes(required)), `${name} missing ${required}`);
  }
  const apkPolicy = steps.find((step) => step.run?.includes('unzip -Z1'));
  assert.ok(apkPolicy, `${name} must inspect actual APK contents`);
  assert.ok(apkPolicy.run.includes("grep -Fxq 'assets/migration/legacy-webstorage.html'"));
  assert.ok(apkPolicy.run.includes("if grep -Eq '^assets/(public/|capacitor\\.(config|plugins)\\.json$)'"));
  assert.match(apkPolicy.run, /exit 1/);
  for (const variant of ['Debug', 'Release']) {
    const tasks = `./gradlew --no-daemon test${variant}UnitTest lint${variant} assemble${variant} process${variant}MainManifest`;
    const build = steps.find((step) => step.run?.includes(tasks));
    assert.ok(build, `${name} must compile, lint, and execute ${variant} unit tests`);
    assert.equal(build['working-directory'], 'android');
    const lower = variant.toLowerCase();
    const policy = `node scripts/assert-merged-manifest.mjs android/app/build/intermediates/merged_manifests/${lower}/process${variant}Manifest/AndroidManifest.xml ${lower}`;
    const assertion = steps.find((step) => step.run === policy);
    assert.ok(assertion, `${name} missing real ${lower} merged manifest assertion`);
    assert.ok(steps.indexOf(assertion) > steps.indexOf(build));
  }
}

const ciSteps = ci.jobs.validate.steps;
assert.ok(ciSteps.some((step) => step.run?.includes('apksigner" verify --verbose --print-certs android/app/build/outputs/apk/debug/app-debug.apk')));
const diagnostic = ciSteps.find((step) => step.uses?.startsWith('actions/upload-artifact@'));
assert.equal(diagnostic.with['retention-days'], 7);
assert.equal(diagnostic.with['if-no-files-found'], 'error');
assert.equal(diagnostic.with.name, 'aureus-debug-${{ github.run_id }}-${{ github.run_attempt }}-${{ github.sha }}');
assert.deepEqual(diagnostic.with.path.trim().split('\n'), [
  'android/app/build/outputs/apk/debug/app-debug.apk', 'app-debug.apk.sha256', 'aureus-tooling-sbom.cdx.json',
]);
assert.ok(ciSteps.some((step) => step.run === 'npm run sbom' && step.name.includes('tooling-only')));

const releaseSteps = release.jobs.validate.steps;
const version = releaseSteps.find((step) => step.id === 'version');
assert.equal(version.run, 'node scripts/derive-version.mjs >> "$GITHUB_OUTPUT"');
assert.deepEqual(version.env, {
  EVENT_NAME: '${{ github.event_name }}', TAG_NAME: '${{ github.ref_name }}',
  INPUT_VERSION_NAME: '${{ inputs.version_name }}', INPUT_VERSION_CODE: '${{ inputs.version_code }}',
});
const signing = releaseSteps.find((step) => step.env?.KEYSTORE_BASE64);
assert.deepEqual(signing.env, {
  KEYSTORE_BASE64: '${{ secrets.AUREUS_ANDROID_KEYSTORE_BASE64 }}',
  KEYSTORE_PASSWORD: '${{ secrets.AUREUS_ANDROID_KEYSTORE_PASSWORD }}',
  KEY_ALIAS: '${{ secrets.AUREUS_ANDROID_KEY_ALIAS }}',
  KEY_PASSWORD: '${{ secrets.AUREUS_ANDROID_KEY_PASSWORD }}',
});
for (const required of [
  'umask 077', 'base64 --decode > "$RUNNER_TEMP/aureus-release.p12"', 'test -s "$RUNNER_TEMP/aureus-release.p12"',
  'ORG_GRADLE_PROJECT_AUREUS_KEYSTORE_FILE', 'ORG_GRADLE_PROJECT_AUREUS_KEYSTORE_PASSWORD',
  'ORG_GRADLE_PROJECT_AUREUS_KEY_ALIAS', 'ORG_GRADLE_PROJECT_AUREUS_KEY_PASSWORD', '>> "$GITHUB_ENV"',
]) assert.ok(signing.run.includes(required), `Private signing handoff missing ${required}`);
for (const name of ['KEYSTORE_BASE64', 'KEYSTORE_PASSWORD', 'KEY_ALIAS', 'KEY_PASSWORD']) {
  assert.ok(signing.run.includes(`test -n "$${name}"`), `Signing must fail on missing ${name}`);
}
const releaseBuild = releaseSteps.find((step) => step.run?.includes('assembleRelease'));
assert.deepEqual(releaseBuild.env, {
  ORG_GRADLE_PROJECT_AUREUS_VERSION_NAME: '${{ steps.version.outputs.version_name }}',
  ORG_GRADLE_PROJECT_AUREUS_VERSION_CODE: '${{ steps.version.outputs.version_code }}',
});
assert.ok(releaseSteps.indexOf(releaseBuild) > releaseSteps.indexOf(signing));
const packaging = releaseSteps.find((step) => step.run?.includes('apksigner'));
for (const required of [
  'source_apk=android/app/build/outputs/apk/release/app-release.apk', 'test -s "$source_apk"',
  'output="release-artifacts/aureus-v${VERSION_NAME}.apk"', 'cp "$source_apk" "$output"',
  '"$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --verbose --print-certs "$output"',
]) assert.ok(packaging.run.includes(required), `Signed APK validation missing ${required}`);
assert.equal(packaging.env.VERSION_NAME, '${{ steps.version.outputs.version_name }}');
const uploads = releaseSteps.filter((step) => step.uses?.startsWith('actions/upload-artifact@'));
assert.equal(uploads.length, 2);
for (const upload of uploads) {
  assert.equal(upload.with.path, 'release-artifacts/*.apk');
  assert.equal(upload.with['if-no-files-found'], 'error');
  assert.ok(releaseSteps.indexOf(upload) > releaseSteps.indexOf(packaging));
}
assert.equal(uploads[0].if, undefined, 'Manual dispatch retains validated artifact output');
assert.equal(uploads[0].with['retention-days'], 14);
assert.equal(uploads[0].with.name, 'aureus-apk-${{ steps.version.outputs.version_name }}-${{ github.run_id }}-${{ github.run_attempt }}');
assert.equal(uploads[1].if, "github.event_name == 'push'");
assert.equal(uploads[1].with['retention-days'], 1);
assert.equal(uploads[1].with.name, 'aureus-tag-release-${{ github.ref_name }}-${{ github.sha }}');
const publication = release.jobs['github-release'];
assert.equal(publication.if, "github.event_name == 'push'", 'Manual dispatch must not publish');
assert.equal(publication.needs, 'validate');
assert.equal(publication['runs-on'], 'ubuntu-24.04');
assert.equal(publication['timeout-minutes'], 10);
assert.deepEqual(publication.permissions, { contents: 'write' });
const download = publication.steps.find((step) => step.uses?.startsWith('actions/download-artifact@'));
assert.equal(download.with.name, uploads[1].with.name);
assert.equal(download.with.path, 'release-artifacts');
const releaseFileCheck = publication.steps.find((step) => step.run?.includes('wc -l'));
assert.ok(releaseFileCheck?.run.includes('test -s "release-artifacts/aureus-${{ github.ref_name }}.apk"'));
assert.ok(releaseFileCheck.run.includes('test "$(find release-artifacts -maxdepth 1 -type f -name \'*.apk\' | wc -l)" -eq 1'));
const publish = publication.steps.find((step) => step.uses?.startsWith('softprops/action-gh-release@'));
assert.ok(publication.steps.indexOf(publish) > publication.steps.indexOf(releaseFileCheck));
assert.deepEqual(publish.with, {
  files: 'release-artifacts/*.apk', fail_on_unmatched_files: true, generate_release_notes: true, overwrite_files: false,
});

const { scripts } = JSON.parse(await readFile(path.join(root, 'package.json'), 'utf8'));
assert.equal(scripts.check, 'npm run test:policy && npm run brand:assert && npm run android:assert && npm run ci:validate');
assert.equal(scripts['test:policy'], 'node --test scripts/derive-version.test.mjs');
assert.equal(scripts['brand:assert'], 'node scripts/assert-brand.mjs');
assert.equal(scripts['android:assert'], 'node scripts/assert-android.mjs');
assert.equal(scripts['ci:validate'], 'node scripts/validate-ci.mjs');
assert.equal(scripts['audit:prod'], 'npm audit --omit=dev --audit-level=low');
assert.equal(scripts['audit:all'], 'npm audit --audit-level=low');
assert.equal(scripts.sbom, 'npm sbom --sbom-format=cyclonedx > aureus-tooling-sbom.cdx.json');
for (const retired of ['dev', 'build', 'build:dev', 'preview', 'bundle:check', 'css:assert']) assert.equal(scripts[retired], undefined);
console.log(`Native push/PR gates, signed release handoff, tooling audits and ${expectedActionPins.size} reviewed action pins validated.`);
