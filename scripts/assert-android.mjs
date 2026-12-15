#!/usr/bin/env node
import assert from 'node:assert/strict';
import { readFile, readdir } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { assertManifestPolicy, parseXml } from './assert-merged-manifest.mjs';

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
// check:legacy-reference runs v2.5.6 TypeScript only. Gradle runs the native suites.
const [manifest, properties, appGradle, rootGradle, settings, variables, wrapper] = await Promise.all([
  read(`${sourceRoot}/AndroidManifest.xml`), read('android/gradle.properties'),
  read('android/app/build.gradle'), read('android/build.gradle'), read('android/settings.gradle'),
  read('android/variables.gradle'), read('android/gradle/wrapper/gradle-wrapper.properties'),
]);
assertManifestPolicy(manifest);
const resource = async (name) => parseXml(await read(`${sourceRoot}/res/xml/${name}.xml`));
for (const [file, name, path] of [
  ['file_paths', 'aureus_exports', 'aureus-exports/'], ['update_paths', 'verified', 'aureus-update/verified/'],
]) {
  const paths = await resource(file);
  assert.equal(paths.tag, 'paths');
  assert.deepEqual(paths.children, [{ tag: 'cache-path', attrs: { name, path }, children: [] }], `${file} may expose only cache/${path}`);
}
const backupRules = await resource('backup_rules');
const extraction = await resource('data_extraction_rules');
assert.equal(backupRules.tag, 'full-backup-content');
assert.equal(extraction.tag, 'data-extraction-rules');
assert.deepEqual(extraction.children.map(({ tag }) => tag).sort(), ['cloud-backup', 'device-transfer']);
for (const rules of [backupRules, ...extraction.children]) {
  const excluded = rules.children.map(({ tag, attrs }) => {
    assert.equal(tag, 'exclude');
    assert.equal(attrs.path, '.');
    return attrs.domain;
  });
  assert.deepEqual(excluded.sort(), ['database', 'device_database', 'device_file', 'device_root', 'device_sharedpref', 'external', 'file', 'root', 'sharedpref'], rules.tag);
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
  workManagerVersion: "'2.10.5'", materialIconsVersion: "'1.7.8'", androidxJunitVersion: "'1.3.0'",
  androidxEspressoCoreVersion: "'3.7.0'", androidxTestCoreVersion: "'1.7.0'", androidxTestRunnerVersion: "'1.7.0'", uiAutomatorVersion: "'2.3.0'",
})) assert.ok(variables.includes(`${name} = ${version}`), `Dependency/SDK pin: ${name}`);
for (const dependency of [
  'androidx.compose:compose-bom:$composeBomVersion', 'androidx.compose.ui:ui', 'androidx.compose.foundation:foundation',
  'androidx.compose.material3:material3', 'androidx.compose.animation:animation',
  'androidx.compose.material:material-icons-extended:$materialIconsVersion', 'androidx.work:work-runtime:$workManagerVersion',
  'androidx.test:runner:$androidxTestRunnerVersion', 'androidx.test.uiautomator:uiautomator:$uiAutomatorVersion',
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
assert.deepEqual(properties.match(/^AUREUS_VERSION_NAME=.*$/gm), ['AUREUS_VERSION_NAME=0.1.0']);
assert.match(appGradle, /versionName\s*=\s*providers\.gradleProperty\("AUREUS_VERSION_NAME"\)\.get\(\)/);
const code = appGradle.match(/versionCode\s*=\s*providers\.gradleProperty\("AUREUS_VERSION_CODE"\).*getOrElse\((\d+)\)/)?.[1];
assert.ok(Number(code) > 2005006 && Number(code) <= 2100000000, 'Local versionCode must permit an in-place upgrade');
// CI signs the verified unsigned artifact in a separate trusted job, never in Gradle.
assert.ok(!/\bsigningConfigs?\b|AUREUS_(?:ANDROID_)?KEY(?:STORE|_)/.test([properties, settings, appGradle, rootGradle, variables].join('\n')), 'Keep signing credentials out of Gradle');
assert.match(appGradle, /proguard-android-optimize\.txt/);
assert.match(appGradle, /ignoreAssetsPattern\s*=\s*'[^']*:public:capacitor\.config\.json:capacitor\.plugins\.json'/);
assert.match(appGradle, /include 'res\/\*\*', 'assets\/migration\/legacy-webstorage\.html'/);
assert.match(appGradle, /exclude 'res\/xml\/config\.xml'/);
assert.match(appGradle, /assets\.setSrcDirs\(\[nativeMain\.dir\('assets'\)\]\)/);
assert.deepEqual([...settings.matchAll(/^include\s+['"]([^'"]+)['"]/gm)].map((match) => match[1]), [':app']);
assert.doesNotMatch(`${settings}\n${rootGradle}\n${appGradle}\n${variables}`, /apply from:.*capacitor|implementation\s+project\(|@capacitor|cordova|flatDir|fileTree|androidx\.webkit/);
assert.match(wrapper, /gradle-8\.14\.3-all\.zip/);
assert.match(wrapper, /distributionSha256Sum=ed1a8d686605fd7c23bdf62c7fc7add1c5b23b2bbc3721e661934ef4a4911d7c/);
console.log('Native Gradle pins, upgrade identity, unsigned build, backup and manifest source policies passed.');

const files = (await readdir(path.join(root, 'android/app/src'), { recursive: true, withFileTypes: true }))
  .filter((entry) => !entry.isDirectory())
  .map((entry) => path.relative(root, path.join(entry.parentPath, entry.name)).split(path.sep).join('/'))
  .filter((file) => !/^android\/app\/src\/(?:androidTest|test)\//.test(file));
const capturePath = `${sourceRoot}/assets/migration/legacy-webstorage.html`;
// A previous local cap sync may have left ignored files. Gradle must exclude all three paths.
const packaged = files.filter((file) => !/^android\/app\/src\/main\/assets\/(?:public\/|capacitor\.(?:config|plugins)\.json$)/.test(file));
assert.deepEqual(packaged.filter((file) => /\/assets\/|\.(?:html?|[cm]?js|css|wasm)$/i.test(file)), [capturePath], 'Only migration HTML may ship');
for (const name of ['backup_rules', 'data_extraction_rules', 'file_paths', 'update_paths']) {
  assert.deepEqual(files.filter((file) => file.endsWith(`/${name}.xml`)), [`${sourceRoot}/res/xml/${name}.xml`], `No variant or qualifier may replace ${name}`);
}
for (const file of files.filter((file) => /\/res\/layout[^/]*\/.*\.xml$/.test(file))) {
  assert.doesNotMatch(await read(file), /WebView|BridgeActivity/, file);
}
const production = files.filter((file) => /\.(?:kt|java)$/.test(file));
const sources = new Map(await Promise.all(production.map(async (file) => [file, await read(file)])));
for (const [file, source] of sources) {
  assert.doesNotMatch(source, /com\.getcapacitor|BridgeActivity|Capacitor\.|addJavascriptInterface|addWebMessageListener|setWebContentsDebuggingEnabled\s*\(\s*true/);
  assert.doesNotMatch(source, /\b(?:setExact|setExactAndAllowWhileIdle|setAlarmClock|requestPermissions)\s*\(/, `No exact alarms or implicit permission prompt: ${file}`);
  if (file !== `${packageRoot}/migration/LegacyWebStorageReader.kt`) {
    assert.doesNotMatch(source, /android\.webkit|\bWebView\s*\(|evaluateJavascript\s*\(/, `WebView belongs only to the temporary migration reader: ${file}`);
  }
}
const reader = await read(`${packageRoot}/migration/LegacyWebStorageReader.kt`);
for (const setting of ['allowFileAccess = false', 'allowContentAccess = false', 'blockNetworkLoads = true', 'blockNetworkImage = true', 'domStorageEnabled = true', 'javaScriptEnabled = true']) {
  assert.ok(reader.includes(setting), `Migration-only WebView restriction: ${setting}`);
}
assert.match(reader, /const val ORIGIN = "https:\/\/localhost"/);
assert.match(reader, /const val CAPTURE_URL = "\$ORIGIN\/_migration\.html"/);
assert.deepEqual([...reader.matchAll(/\.loadUrl\(([^)]*)\)/g)].map((match) => match[1]), ['CAPTURE_URL']);
assert.match(reader, /migration\/legacy-webstorage\.html/);
assert.match(reader, /Content-Security-Policy/);
assert.match(reader, /default-src 'none'/);
assert.match(reader, /shouldInterceptRequest/);
assert.match(reader, /shouldOverrideUrlLoading/);
assert.match(reader, /MIXED_CONTENT_NEVER_ALLOW/);
assert.match(reader, /\.destroy\(\)/);
assert.doesNotMatch(reader, /setDataDirectorySuffix|file:\/\/|appassets\.androidplatform\.net|clearData\s*\(|deleteAllData\s*\(|clearCache\s*\(/);
const capture = await read(capturePath);
assert.equal([...capture.matchAll(/<script\b/gi)].length, 1);
assert.doesNotMatch(capture, /<script[^>]*\bsrc\s*=|<(?:iframe|img|link|object|embed)\b|\b(?:fetch|XMLHttpRequest|WebSocket|sendBeacon)\s*\(|\.(?:setItem|removeItem|clear)\s*\(/i);
assert.match(capture, /https:\/\/localhost\/_migration\.html/);
assert.match(capture, /window\.localStorage/);
const voice = await read(`${packageRoot}/platform/AndroidVoiceInput.kt`);
assert.match(voice, /SpeechRecognizer\.createSpeechRecognizer/);
assert.match(voice, /\.setRecognitionListener\([\s\S]*\.startListening\(/);
assert.match(voice, /"id-ID"/);
assert.match(voice, /\.destroy\(\)/);
assert.match(voice, /Manifest\.permission\.RECORD_AUDIO/);
const backup = await read(`${packageRoot}/platform/BackupFiles.kt`);
for (const required of ['aureus-exports', 'cacheDir', '.fileprovider', 'FLAG_GRANT_READ_URI_PERMISSION', 'ClipData', 'ACTION_OPEN_DOCUMENT', 'CATEGORY_OPENABLE', 'application/json', 'text/csv', 'createChooser']) {
  assert.ok(backup.includes(required), `Native file sharing: ${required}`);
}
assert.doesNotMatch(backup, /getExternalStorage|MANAGE_EXTERNAL_STORAGE|FLAG_GRANT_WRITE_URI_PERMISSION/);
for (const name of ['ReminderReceiver', 'ReminderRescheduleReceiver', 'AndroidReminderScheduler', 'AndroidVoiceInput']) {
  assert.ok([...sources.values()].some((source) => source.includes('package com.aureus.moneytracking.platform\n') && new RegExp(`class ${name}\\b`).test(source)), `Missing native adapter ${name}`);
}
for (const name of ['TimedNotificationPublisher', 'NotificationDismissReceiver', 'LocalNotificationRestoreReceiver']) {
  assert.ok([...sources.values()].some((source) => source.includes('package com.capacitorjs.plugins.localnotifications\n') && new RegExp(`class ${name}\\b`).test(source)), `Missing legacy compatibility receiver ${name}`);
}
console.log('Source checks passed for migration, speech, file sharing and reminder adapters.');
const activity = sources.get(`${packageRoot}/MainActivity.kt`);
assert.ok(activity && !files.includes(`${packageRoot}/MainActivity.java`), 'Expected one native MainActivity.kt');
assert.match(activity, /:\s*ComponentActivity\b/);
assert.match(activity, /setContent\s*\{/);
assert.match(activity, /installSplashScreen\(\)/);
const ui = [...sources].filter(([file]) => file.includes('/ui/') || file.endsWith('/MainActivity.kt')).map(([, source]) => source).join('\n');
assert.ok(/collectAsStateWithLifecycle/.test(ui), 'Expected lifecycle-aware Compose state');
assert.ok(/(?:BackHandler|PredictiveBackHandler)\s*\(/.test(ui), 'Expected native Back dismissal');
console.log('Native activity source policy passed. Static checks do not execute Kotlin.');
