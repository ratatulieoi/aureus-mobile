#!/usr/bin/env node
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { readFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const applicationId = 'com.aureus.moneytracking';
const dynamicPermission = `${applicationId}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`;
const legacy = 'com.capacitorjs.plugins.localnotifications';
const receivers = new Map([
  [`${applicationId}.platform.ReminderReceiver`, []],
  [`${applicationId}.platform.ReminderRescheduleReceiver`, ['BOOT_COMPLETED', 'MY_PACKAGE_REPLACED', 'TIME_SET', 'TIMEZONE_CHANGED', 'USER_UNLOCKED']],
  [`${legacy}.TimedNotificationPublisher`, []],
  [`${legacy}.NotificationDismissReceiver`, []],
  [`${legacy}.LocalNotificationRestoreReceiver`, ['BOOT_COMPLETED', 'LOCKED_BOOT_COMPLETED', 'QUICKBOOT_POWERON']],
]);

// AndroidX WorkManager 2.10.5 and ProfileInstaller. Only these three exported components
// are allowed besides MainActivity, and each requires its system-only permission.
const systemComponents = new Map([
  ['androidx.work.impl.background.systemjob.SystemJobService', 'BIND_JOB_SERVICE'],
  ['androidx.work.impl.diagnostics.DiagnosticsReceiver', 'DUMP'],
  ['androidx.profileinstaller.ProfileInstallReceiver', 'DUMP'],
]);
const privateServices = ['androidx.work.impl.background.systemalarm.SystemAlarmService', 'androidx.work.impl.foreground.SystemForegroundService'];
const privateReceivers = [
  'androidx.work.impl.utils.ForceStopRunnable$BroadcastReceiver',
  ...['RescheduleReceiver', 'ConstraintProxyUpdateReceiver', 'ConstraintProxy$BatteryChargingProxy', 'ConstraintProxy$BatteryNotLowProxy',
    'ConstraintProxy$StorageNotLowProxy', 'ConstraintProxy$NetworkStateProxy'].map((name) => `androidx.work.impl.background.systemalarm.${name}`),
];

// Node 22 has no XML parser. Use the Ubuntu runner's standard library for namespace-aware
// parsing of both source and generated XML, not regexes over comments or attribute order.
export function parseXml(source) {
  return JSON.parse(execFileSync('python3', ['-I', '-c', `
import json, sys, xml.etree.ElementTree as ET

def node(element):
    attrs = {key.replace('{http://schemas.android.com/apk/res/android}', 'android:')
                .replace('{http://schemas.android.com/tools}', 'tools:'): value
             for key, value in element.attrib.items()}
    return dict(tag=element.tag, attrs=attrs, children=[node(child) for child in element])

print(json.dumps(node(ET.fromstring(sys.stdin.buffer.read()))))
`], { input: source, encoding: 'utf8' }));
}

const all = (parent, tag) => parent.children.filter((child) => child.tag === tag);
const nameOf = (node) => node.attrs['android:name'];
const qualified = (node) => nameOf(node)?.replace(/^\./, `${applicationId}.`);
function one(parent, tag) {
  const matches = all(parent, tag);
  assert.equal(matches.length, 1, `Expected one <${tag}> in <${parent.tag}>`);
  return matches[0];
}
function requireAttributes(node, expected) {
  for (const [key, value] of Object.entries(expected)) {
    assert.equal(node.attrs[`android:${key}`], value, `${nameOf(node) ?? node.tag}: android:${key}`);
  }
}

function checkPermissions(manifest, merged) {
  const required = ['INTERNET', 'ACCESS_NETWORK_STATE', 'REQUEST_INSTALL_PACKAGES', 'RECORD_AUDIO', 'POST_NOTIFICATIONS', 'RECEIVE_BOOT_COMPLETED']
    .map((name) => `android.permission.${name}`);
  const allowed = merged ? [...required, 'android.permission.WAKE_LOCK', 'android.permission.FOREGROUND_SERVICE', dynamicPermission] : required;
  const permissions = new Set();
  for (const entry of manifest.children.filter(({ tag }) => tag.startsWith('uses-permission'))) {
    assert.equal(entry.tag, 'uses-permission', 'No alternate permission declarations');
    if (!merged && entry.attrs['tools:node'] === 'remove') continue;
    const name = nameOf(entry);
    assert.ok(allowed.includes(name), `Unexpected permission: ${name}`);
    assert.ok(!permissions.has(name), `Duplicate permission: ${name}`);
    assert.equal(entry.attrs['android:maxSdkVersion'], undefined, `Permission unexpectedly limited: ${name}`);
    permissions.add(name);
  }
  for (const name of required) assert.ok(permissions.has(name), `Missing ${name}`);
  const declarations = all(manifest, 'permission');
  assert.equal(declarations.length, Number(permissions.has(dynamicPermission)));
  if (declarations.length) requireAttributes(declarations[0], { name: dynamicPermission, protectionLevel: 'signature' });

  const queries = one(manifest, 'queries');
  const intent = one(queries, 'intent');
  assert.equal(queries.children.length, 1, 'Only speech service visibility is allowed');
  assert.equal(intent.children.length, 1);
  assert.equal(nameOf(one(intent, 'action')), 'android.speech.RecognitionService');
}

function checkProviders(application, merged) {
  const prefix = merged ? applicationId : '${applicationId}';
  const providers = new Map([
    ['androidx.core.content.FileProvider', ['fileprovider', '@xml/file_paths']],
    [`${applicationId}.update.UpdateFileProvider`, ['updates', '@xml/update_paths']],
  ]);
  if (merged) providers.set('androidx.startup.InitializationProvider', ['androidx-startup']);
  for (const provider of all(application, 'provider')) {
    const name = qualified(provider);
    assert.ok(providers.has(name), `Unreviewed or duplicate provider: ${name}`);
    const [authority, resource] = providers.get(name);
    providers.delete(name);
    requireAttributes(provider, { exported: 'false', authorities: `${prefix}.${authority}` });
    if (resource) {
      requireAttributes(provider, { grantUriPermissions: 'true' });
      assert.equal(provider.children.length, 1, 'Only one FileProvider paths declaration is allowed');
      requireAttributes(one(provider, 'meta-data'), { name: 'android.support.FILE_PROVIDER_PATHS', resource });
    } else {
      assert.notEqual(provider.attrs['android:grantUriPermissions'], 'true');
      assert.ok(all(provider, 'meta-data').some((entry) => nameOf(entry) === 'androidx.work.WorkManagerInitializer'
        && entry.attrs['android:value'] === 'androidx.startup'), 'WorkManager initializer missing');
    }
  }
  assert.deepEqual([...providers.keys()], [], 'Required provider missing');
}

function checkComponents(application, merged) {
  const pending = new Map(receivers);
  for (const component of [...all(application, 'receiver'), ...all(application, 'service')]) {
    const name = qualified(component);
    const service = component.tag === 'service';
    assert.equal(component.attrs['android:directBootAware'] ?? 'false', 'false', `${name}: android:directBootAware must be false for credential-protected storage`);
    if (!merged && service && name === 'androidx.room.MultiInstanceInvalidationService' && component.attrs['tools:node'] === 'remove') continue;
    if (merged && systemComponents.has(name)) {
      assert.equal(service, name.endsWith('Service'));
      requireAttributes(component, { exported: 'true', permission: `android.permission.${systemComponents.get(name)}` });
      continue;
    }
    requireAttributes(component, { exported: 'false' });
    if (merged && (service ? privateServices : privateReceivers).includes(name)) continue;
    assert.ok(!service && pending.has(name), `Unreviewed or duplicate ${component.tag}: ${name}`);
    const actions = pending.get(name);
    pending.delete(name);
    assert.ok([undefined, 'true'].includes(component.attrs['android:enabled']), `${name} must be enabled`);
    assert.equal(all(component, 'intent-filter').length, Number(actions.length > 0), `${name} intent filters`);
    if (actions.length) {
      const filter = one(component, 'intent-filter');
      assert.equal(filter.children.length, actions.length);
      assert.deepEqual(all(filter, 'action').map(nameOf).sort(), actions.map((action) => `android.intent.action.${action}`).sort(), `${name} actions`);
    }
  }
  assert.deepEqual([...pending.keys()], [], 'Required reminder receiver missing');
}

export function assertManifestPolicy(source, { merged = false, variant = 'release' } = {}) {
  assert.ok(['debug', 'release'].includes(variant), 'Unknown manifest variant');
  const manifest = parseXml(source);
  assert.equal(manifest.tag, 'manifest');
  assert.equal(manifest.attrs['android:sharedUserId'], undefined);
  if (merged) {
    assert.equal(manifest.attrs.package, applicationId);
    const code = Number(manifest.attrs['android:versionCode']);
    assert.ok(Number.isInteger(code) && code > 2005006 && code <= 2100000000, 'Version code must permit an upgrade over v2.5.6');
    assert.equal(manifest.attrs['android:versionName'], '0.1.0');
  }
  checkPermissions(manifest, merged);
  const app = one(manifest, 'application');
  requireAttributes(app, {
    allowBackup: 'false', fullBackupContent: '@xml/backup_rules', dataExtractionRules: '@xml/data_extraction_rules',
    usesCleartextTraffic: 'false', networkSecurityConfig: undefined, icon: '@mipmap/ic_launcher',
    roundIcon: '@mipmap/ic_launcher_round', theme: '@style/AppTheme', label: '@string/app_name',
  });
  assert.equal(app.attrs['android:debuggable'] ?? 'false', String(merged && variant === 'debug'), 'Variant debuggability mismatch');
  assert.equal(app.attrs['android:directBootAware'] ?? 'false', 'false');
  assert.equal(all(app, 'activity-alias').length, 0, 'No alternate entry point');
  const activity = one(app, 'activity');
  assert.equal(qualified(activity), `${applicationId}.MainActivity`);
  requireAttributes(activity, { exported: 'true', windowSoftInputMode: 'adjustResize', theme: '@style/AppTheme.NoActionBarLaunch' });
  const filter = one(activity, 'intent-filter');
  assert.equal(filter.children.length, 2);
  assert.equal(nameOf(one(filter, 'action')), 'android.intent.action.MAIN');
  assert.equal(nameOf(one(filter, 'category')), 'android.intent.category.LAUNCHER');
  checkProviders(app, merged);
  checkComponents(app, merged);
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const [, , manifestPath, variant] = process.argv;
  assert.ok(manifestPath && variant, 'Usage: node scripts/assert-merged-manifest.mjs <merged AndroidManifest.xml> <debug|release>');
  assertManifestPolicy(await readFile(manifestPath, 'utf8'), { merged: true, variant });
  console.log(`Merged ${variant} manifest policy passed: ${path.normalize(manifestPath)}`);
}
