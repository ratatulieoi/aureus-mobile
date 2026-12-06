#!/usr/bin/env node
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const applicationId = 'com.aureus.moneytracking';
const receiverActions = new Map([
  [`${applicationId}.platform.ReminderReceiver`, []],
  [`${applicationId}.platform.ReminderRescheduleReceiver`, [
    'BOOT_COMPLETED', 'MY_PACKAGE_REPLACED', 'TIME_SET', 'TIMEZONE_CHANGED', 'USER_UNLOCKED',
  ]],
  ['com.capacitorjs.plugins.localnotifications.TimedNotificationPublisher', []],
  ['com.capacitorjs.plugins.localnotifications.NotificationDismissReceiver', []],
  ['com.capacitorjs.plugins.localnotifications.LocalNotificationRestoreReceiver', [
    'BOOT_COMPLETED', 'LOCKED_BOOT_COMPLETED', 'QUICKBOOT_POWERON',
  ]],
]);

// Shared by source and merged checks. The CLI always requires a real merged package identity.
export function assertManifestPolicy(source, { merged = false, variant = 'release' } = {}) {
  const xml = source.replace(/<!--[\s\S]*?-->/g, '');
  if (merged) assert.equal(attribute(tag(xml, 'manifest'), 'package'), applicationId);
  const application = tag(xml, 'application');
  for (const [name, value] of Object.entries({
    allowBackup: 'false',
    fullBackupContent: '@xml/backup_rules',
    dataExtractionRules: '@xml/data_extraction_rules',
    usesCleartextTraffic: 'false',
    icon: '@mipmap/ic_launcher',
    roundIcon: '@mipmap/ic_launcher_round',
    theme: '@style/AppTheme',
  })) assert.equal(attribute(application, `android:${name}`), value, `Application ${name}`);
  assert.equal(attribute(application, 'android:debuggable') === 'true', merged && variant === 'debug', 'Variant debuggability mismatch');
  assert.equal(attribute(application, 'android:networkSecurityConfig'), undefined, 'No alternate network policy');

  const permissions = tags(xml, 'uses-permission').filter((entry) => attribute(entry, 'tools:node') !== 'remove')
    .map((entry) => attribute(entry, 'android:name'));
  const requiredPermissions = ['INTERNET', 'RECORD_AUDIO', 'POST_NOTIFICATIONS', 'RECEIVE_BOOT_COMPLETED']
    .map((name) => `android.permission.${name}`);
  for (const permission of requiredPermissions) assert.ok(permissions.includes(permission), `Missing ${permission}`);
  for (const permission of permissions) {
    assert.ok([...requiredPermissions, `${applicationId}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`].includes(permission), `Unexpected permission: ${permission}`);
  }
  assert.equal(tags(xml, 'uses-permission-sdk-23').length, 0, 'No alternate permission declarations');
  const queries = block(xml, 'queries');
  assert.deepEqual(tags(queries, 'action').map((entry) => attribute(entry, 'android:name')), ['android.speech.RecognitionService']);
  assert.equal(tags(queries, 'package').length + tags(queries, 'provider').length, 0, 'No broad package visibility');

  const activities = blocks(xml, 'activity');
  assert.equal(activities.length, 1, 'Exactly one launcher activity');
  const activity = activities[0];
  assert.ok(['.MainActivity', `${applicationId}.MainActivity`].includes(attribute(tag(activity, 'activity'), 'android:name')));
  assert.equal(attribute(tag(activity, 'activity'), 'android:exported'), 'true');
  assert.equal(attribute(tag(activity, 'activity'), 'android:windowSoftInputMode'), 'adjustResize');
  assert.equal(attribute(tag(activity, 'activity'), 'android:theme'), '@style/AppTheme.NoActionBarLaunch');
  assert.deepEqual(tags(activity, 'action').map((entry) => attribute(entry, 'android:name')), ['android.intent.action.MAIN']);
  assert.deepEqual(tags(activity, 'category').map((entry) => attribute(entry, 'android:name')), ['android.intent.category.LAUNCHER']);
  assert.equal(tags(xml, 'activity-alias').length, 0, 'No second launcher or activity alias');
  assert.equal(tags(xml, 'service').length, 0, 'No unreviewed background service');

  const providers = blocks(xml, 'provider');
  const provider = providers.find((entry) => attribute(tag(entry, 'provider'), 'android:name') === 'androidx.core.content.FileProvider');
  assert.ok(provider, 'FileProvider is missing');
  const providerTag = tag(provider, 'provider');
  assert.equal(attribute(providerTag, 'android:authorities'), merged ? `${applicationId}.fileprovider` : '${applicationId}.fileprovider');
  assert.equal(attribute(providerTag, 'android:grantUriPermissions'), 'true');
  const metadata = tags(provider, 'meta-data');
  assert.equal(metadata.length, 1);
  assert.equal(attribute(metadata[0], 'android:name'), 'android.support.FILE_PROVIDER_PATHS');
  assert.equal(attribute(metadata[0], 'android:resource'), '@xml/file_paths');
  for (const entry of providers) {
    const providerEntry = tag(entry, 'provider');
    assert.equal(attribute(providerEntry, 'android:exported'), 'false', 'Provider must remain private');
    assert.ok(['androidx.core.content.FileProvider', 'androidx.startup.InitializationProvider'].includes(attribute(providerEntry, 'android:name')), 'Unreviewed provider');
  }

  const receivers = blocks(xml, 'receiver');
  for (const [name, actions] of receiverActions) {
    const matches = receivers.filter((entry) => attribute(tag(entry, 'receiver'), 'android:name') === name);
    assert.equal(matches.length, 1, `Required receiver: ${name}`);
    const receiver = tag(matches[0], 'receiver');
    assert.equal(attribute(receiver, 'android:exported'), 'false', `${name} must remain private`);
    assert.notEqual(attribute(receiver, 'android:directBootAware'), 'true', 'Ledger is credential-protected');
    assert.deepEqual(tags(matches[0], 'action').map((entry) => attribute(entry, 'android:name')).sort(), actions.map((action) => `android.intent.action.${action}`).sort(), `${name} actions`);
  }
  for (const entry of receivers) {
    const receiver = tag(entry, 'receiver');
    const name = attribute(receiver, 'android:name');
    if (receiverActions.has(name)) continue;
    assert.equal(name, 'androidx.profileinstaller.ProfileInstallReceiver', 'Unreviewed receiver');
    assert.equal(attribute(receiver, 'android:permission'), 'android.permission.DUMP', 'Profile installer must require system DUMP permission');
  }
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const manifestPath = process.argv[2];
  assert.ok(manifestPath, 'Usage: node scripts/assert-merged-manifest.mjs <merged AndroidManifest.xml> [debug|release]');
  const variant = process.argv[3] ?? 'release';
  assert.ok(['debug', 'release'].includes(variant), 'Unknown manifest variant');
  const manifest = await readFile(manifestPath, 'utf8');
  assertManifestPolicy(manifest, { merged: true, variant });
  console.log(`Merged ${variant} manifest policy passed: ${path.normalize(manifestPath)}`);
}

function tags(xml, name) {
  return [...xml.matchAll(new RegExp(`<${name}(?=[\\s/>])[^>]*>`, 'g'))].map((match) => match[0]);
}

function tag(xml, name) {
  const result = tags(xml, name)[0];
  assert.ok(result, `<${name}> not found`);
  return result;
}

function blocks(xml, name) {
  return [...xml.matchAll(new RegExp(`<${name}(?=[\\s/>])[^>]*?(?:/>|>[\\s\\S]*?</${name}>)`, 'g'))].map((match) => match[0]);
}

function block(xml, name) {
  const result = blocks(xml, name)[0];
  assert.ok(result, `<${name}> not found`);
  return result;
}

function attribute(xmlTag, name) {
  return xmlTag.match(new RegExp(`${name.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}="([^"]+)"`))?.[1];
}
