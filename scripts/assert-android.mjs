#!/usr/bin/env node
import assert from 'node:assert/strict';
import { readFile, readdir } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { assertManifestPolicy } from './assert-merged-manifest.mjs';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const read = (relativePath) => readFile(path.join(root, relativePath), 'utf8');
const sourceRoot = 'android/app/src/main';
const packageRoot = `${sourceRoot}/java/com/aureus/moneytracking`;

// Check migration map, not proof of runtime behavior:
// export-file.ts -> platform/BackupFiles.kt and FileProvider; React Back -> Compose BackHandler.
// Capacitor plugin assertions -> native permissions, receiver registrations and adapter policies.
// assert-production-css.mjs: WebKit blur-prefix checks retire with the unshipped CSS.
// check-bundle.mjs + check-bundle.test.mjs: Vite JS budgets retire; CI rejects web assets in actual APKs.
// AppCompat/cutout host checks retire; native splash checks remain in assert-brand.mjs, layout in lint.
// Web ESLint/tsc/Vitest are not native evidence. check:legacy-reference keeps the nine domain oracles.
// Finance/backup/voice TypeScript cases still need one-for-one Kotlin ports and execution in CI.
const [manifest, filePaths, backupRules, extractionRules, appGradle, rootGradle, settings, variables, wrapper] = await Promise.all([
  read(`${sourceRoot}/AndroidManifest.xml`), read(`${sourceRoot}/res/xml/file_paths.xml`),
  read(`${sourceRoot}/res/xml/backup_rules.xml`), read(`${sourceRoot}/res/xml/data_extraction_rules.xml`),
  read('android/app/build.gradle'), read('android/build.gradle'), read('android/settings.gradle'),
  read('android/variables.gradle'), read('android/gradle/wrapper/gradle-wrapper.properties'),
]);
assertManifestPolicy(manifest);
assert.deepEqual([...filePaths.matchAll(/<(\w+-path)\b[^>]*>/g)].map((match) => match[0]), [
  '<cache-path name="aureus_exports" path="aureus-exports/" />',
], 'FileProvider may expose only cache/aureus-exports');
for (const domain of ['root', 'file', 'database', 'sharedpref', 'external', 'device_root', 'device_file', 'device_database', 'device_sharedpref']) {
  const rule = `<exclude\\s+domain="${domain}"\\s+path="\\."\\s*/>`;
  assert.equal([...backupRules.matchAll(new RegExp(rule, 'g'))].length, 1, `Backup excludes ${domain}`);
  for (const section of ['cloud-backup', 'device-transfer']) {
    const content = extractionRules.match(new RegExp(`<${section}>[\\s\\S]*?</${section}>`))?.[0];
    assert.ok(content, `${section} rules missing`);
    assert.equal([...content.matchAll(new RegExp(rule, 'g'))].length, 1, `${section} excludes ${domain}`);
  }
}

for (const [plugin, version] of [
  ['com.android.application', '8.13.2'], ['org.jetbrains.kotlin.android', '2.3.10'],
  ['org.jetbrains.kotlin.plugin.compose', '2.3.10'], ['org.jetbrains.kotlin.plugin.serialization', '2.3.10'],
]) {
  assert.ok(rootGradle.includes(`id '${plugin}' version '${version}' apply false`), `${plugin} pin`);
  assert.ok(appGradle.includes(`id '${plugin}'`), `${plugin} applied to app`);
}
for (const [name, version] of Object.entries({
  minSdkVersion: '24', compileSdkVersion: '36', targetSdkVersion: '36', buildToolsVersion: "'36.0.0'",
  composeBomVersion: "'2025.10.01'", androidxActivityVersion: "'1.11.0'", androidxLifecycleVersion: "'2.9.4'",
  androidxCoreVersion: "'1.17.0'", coreSplashScreenVersion: "'1.2.0'", coroutinesVersion: "'1.10.2'",
  serializationJsonVersion: "'1.9.0'", desugarJdkLibsVersion: "'2.1.5'", junitVersion: "'4.13.2'",
})) assert.ok(variables.includes(`${name} = ${version}`), `Dependency/SDK pin: ${name}`);
for (const dependency of [
  'androidx.compose:compose-bom:$composeBomVersion', 'androidx.compose.ui:ui', 'androidx.compose.foundation:foundation',
  'androidx.compose.material3:material3',
  'androidx.activity:activity-compose:$androidxActivityVersion',
  'androidx.lifecycle:lifecycle-runtime-ktx:$androidxLifecycleVersion',
  'androidx.lifecycle:lifecycle-runtime-compose:$androidxLifecycleVersion',
  'androidx.lifecycle:lifecycle-viewmodel-compose:$androidxLifecycleVersion',
  'androidx.core:core-ktx:$androidxCoreVersion', 'androidx.core:core-splashscreen:$coreSplashScreenVersion',
  'org.jetbrains.kotlinx:kotlinx-coroutines-android:$coroutinesVersion',
  'org.jetbrains.kotlinx:kotlinx-serialization-json:$serializationJsonVersion',
  'com.android.tools:desugar_jdk_libs:$desugarJdkLibsVersion', 'junit:junit:$junitVersion',
]) assert.ok(appGradle.includes(dependency), `Native dependency: ${dependency}`);
assert.match(appGradle, /compose\s*=\s*true/);
assert.match(appGradle, /coreLibraryDesugaringEnabled\s*=\s*true/);
assert.match(appGradle, /sourceCompatibility\s*=\s*JavaVersion.VERSION_17/);
assert.match(appGradle, /targetCompatibility\s*=\s*JavaVersion.VERSION_17/);
assert.match(appGradle, /jvmTarget\s*=\s*org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17/);
assert.match(appGradle, /minifyEnabled\s*=\s*false/);
assert.match(appGradle, /shrinkResources\s*=\s*false/);
assert.doesNotMatch(appGradle, /(?:minifyEnabled|shrinkResources)\s*=\s*true/);
assert.match(appGradle, /namespace\s*=\s*"com\.aureus\.moneytracking"/);
assert.match(appGradle, /applicationId\s*=\s*"com\.aureus\.moneytracking"/);
assert.doesNotMatch(appGradle, /applicationIdSuffix/);
assert.match(appGradle, /versionCode\s*=\s*providers\.gradleProperty\("AUREUS_VERSION_CODE"\).*getOrElse\(2005006\)/);
assert.match(appGradle, /versionName\s*=\s*providers\.gradleProperty\("AUREUS_VERSION_NAME"\)\.getOrElse\("2\.5\.6"\)/);
for (const name of ['KEYSTORE_FILE', 'KEYSTORE_PASSWORD', 'KEY_ALIAS', 'KEY_PASSWORD']) {
  assert.ok(appGradle.includes(`providers.gradleProperty("AUREUS_${name}")`), `Signing property: ${name}`);
}
assert.match(appGradle, /signingConfig\s*=\s*signingConfigs\.release/);
assert.match(appGradle, /ignoreAssetsPattern\s*=\s*'[^']*:public:capacitor\.config\.json:capacitor\.plugins\.json'/);
assert.deepEqual([...settings.matchAll(/^include\s+['"]([^'"]+)['"]/gm)].map((match) => match[1]), [':app']);
assert.doesNotMatch(`${settings}\n${rootGradle}\n${appGradle}\n${variables}`, /apply from:.*capacitor|implementation\s+project\(|@capacitor|cordova|flatDir|fileTree|androidx\.webkit/);
assert.match(wrapper, /gradle-8\.14\.3-all\.zip/);
assert.match(wrapper, /distributionSha256Sum=ed1a8d686605fd7c23bdf62c7fc7add1c5b23b2bbc3721e661934ef4a4911d7c/);
console.log('Native Gradle pins, identity, signing properties, backup and manifest source policies passed.');

const files = await walk(`${sourceRoot}/java`);
const production = files.filter((file) => /\.(?:kt|java)$/.test(file));
const sources = new Map(await Promise.all(production.map(async (file) => [file, await read(file)])));
const activity = await read(`${packageRoot}/MainActivity.kt`);
assert.ok(!files.includes(`${packageRoot}/MainActivity.java`), 'UI owner must replace BridgeActivity, not retain it');
assert.match(activity, /:\s*ComponentActivity\b/);
assert.match(activity, /setContent\s*\{/);
const ui = [...sources].filter(([file]) => file.includes('/ui/') || file.endsWith('/MainActivity.kt')).map(([, source]) => source).join('\n');
assert.match(ui, /collectAsStateWithLifecycle/);
assert.match(ui, /(?:BackHandler|PredictiveBackHandler)\s*\(/, 'Native Back dismissal must be explicit; IME-first behavior still needs device evidence');
for (const [file, source] of sources) {
  assert.doesNotMatch(source, /com\.getcapacitor|BridgeActivity|Capacitor\.|addJavascriptInterface|setWebContentsDebuggingEnabled\s*\(\s*true/);
  assert.doesNotMatch(source, /\b(?:setExact|setExactAndAllowWhileIdle|setAlarmClock|requestPermissions)\s*\(/, `No exact alarms or implicit permission prompt: ${file}`);
  if (!file.endsWith('/migration/LegacyWebStorageReader.kt')) {
    assert.doesNotMatch(source, /android\.webkit|\bWebView\s*\(|evaluateJavascript\s*\(/, `WebView belongs only to the temporary migration reader: ${file}`);
  }
}
const reader = await read(`${packageRoot}/migration/LegacyWebStorageReader.kt`);
for (const setting of ['allowFileAccess = false', 'allowContentAccess = false', 'blockNetworkLoads = true', 'blockNetworkImage = true', 'domStorageEnabled = true', 'javaScriptEnabled = true']) {
  assert.ok(reader.includes(setting), `Migration-only WebView restriction: ${setting}`);
}
assert.match(reader, /https:\/\/localhost/);
assert.match(reader, /shouldInterceptRequest/);
assert.match(reader, /shouldOverrideUrlLoading/);
assert.match(reader, /MIXED_CONTENT_NEVER_ALLOW/);
assert.match(reader, /\.destroy\(\)/);
assert.doesNotMatch(reader, /setDataDirectorySuffix|file:\/\/|appassets\.androidplatform\.net|clearData\s*\(|deleteAllData\s*\(|clearCache\s*\(/);
const capture = await read(`${sourceRoot}/assets/migration/legacy-webstorage.html`);
assert.equal([...capture.matchAll(/<script\b/g)].length, 1);
assert.doesNotMatch(capture, /<script[^>]*\bsrc=|<(?:iframe|img|link)\b|\b(?:fetch|XMLHttpRequest|WebSocket)\s*\(|localStorage\.(?:setItem|removeItem|clear)\s*\(/);
assert.match(capture, /https:\/\/localhost/);
const backup = await read(`${packageRoot}/platform/BackupFiles.kt`);
for (const required of ['aureus-exports', 'cacheDir', '.fileprovider', 'FLAG_GRANT_READ_URI_PERMISSION', 'ClipData', 'ACTION_OPEN_DOCUMENT', 'CATEGORY_OPENABLE', 'application/json', 'createChooser']) {
  assert.ok(backup.includes(required), `Native file sharing: ${required}`);
}
assert.doesNotMatch(backup, /getExternalStorage|MANAGE_EXTERNAL_STORAGE|FLAG_GRANT_WRITE_URI_PERMISSION/);
for (const name of ['ReminderReceiver', 'ReminderRescheduleReceiver', 'AndroidReminderScheduler', 'AndroidVoiceInput']) {
  assert.ok([...sources.values()].some((source) => source.includes('package com.aureus.moneytracking.platform\n') && new RegExp(`class ${name}\\b`).test(source)), `Missing native adapter ${name}`);
}
for (const name of ['TimedNotificationPublisher', 'NotificationDismissReceiver', 'LocalNotificationRestoreReceiver']) {
  assert.ok([...sources.values()].some((source) => source.includes('package com.capacitorjs.plugins.localnotifications\n') && new RegExp(`class ${name}\\b`).test(source)), `Missing legacy compatibility receiver ${name}`);
}
console.log('Native source policies passed. Static checks do not execute Kotlin, migration, recognition, Back, or alarms.');

async function walk(directory) {
  const entries = await readdir(path.join(root, directory), { withFileTypes: true });
  return (await Promise.all(entries.map((entry) => {
    const name = `${directory}/${entry.name}`;
    return entry.isDirectory() ? walk(name) : [name];
  }))).flat();
}
