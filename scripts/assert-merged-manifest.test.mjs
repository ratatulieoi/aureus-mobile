import assert from 'node:assert/strict';
import test from 'node:test';
import { assertManifestPolicy } from './assert-merged-manifest.mjs';

const id = 'com.aureus.moneytracking';
const legacy = 'com.capacitorjs.plugins.localnotifications';
const action = (name) => `<action android:name="android.intent.action.${name}"/>`;
const receiver = (name, actions = []) => `<receiver android:name="${name}" android:exported="false">
  ${actions.length ? `<intent-filter>${actions.map(action).join('')}</intent-filter>` : ''}</receiver>`;
const provider = (name, suffix, xml) => `<provider android:name="${name}" android:authorities="${id}.${suffix}"
  android:exported="false" android:grantUriPermissions="true">
  <meta-data android:name="android.support.FILE_PROVIDER_PATHS" android:resource="@xml/${xml}"/></provider>`;
const permissions = ['INTERNET', 'ACCESS_NETWORK_STATE', 'REQUEST_INSTALL_PACKAGES', 'RECORD_AUDIO',
  'RECEIVE_BOOT_COMPLETED', 'POST_NOTIFICATIONS', 'WAKE_LOCK', 'FOREGROUND_SERVICE'];
const manifest = `<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="${id}" android:versionCode="2005007" android:versionName="0.1.0">
  ${permissions.map((name) => `<uses-permission android:name="android.permission.${name}"/>`).join('')}
  <queries><intent><action android:name="android.speech.RecognitionService"/></intent></queries>
  <application android:allowBackup="false" android:fullBackupContent="@xml/backup_rules" android:dataExtractionRules="@xml/data_extraction_rules"
      android:usesCleartextTraffic="false" android:icon="@mipmap/ic_launcher" android:roundIcon="@mipmap/ic_launcher_round"
      android:theme="@style/AppTheme" android:label="@string/app_name">
    <activity android:name="${id}.MainActivity" android:exported="true" android:theme="@style/AppTheme.NoActionBarLaunch"
        android:windowSoftInputMode="adjustResize">
      <intent-filter>${action('MAIN')}<category android:name="android.intent.category.LAUNCHER"/></intent-filter>
    </activity>
    ${provider('androidx.core.content.FileProvider', 'fileprovider', 'file_paths')}
    ${provider(`${id}.update.UpdateFileProvider`, 'updates', 'update_paths')}
    <provider android:name="androidx.startup.InitializationProvider" android:authorities="${id}.androidx-startup" android:exported="false">
      <meta-data android:name="androidx.work.WorkManagerInitializer" android:value="androidx.startup"/>
    </provider>
    ${receiver(`${id}.platform.ReminderReceiver`)}
    ${receiver(`${id}.platform.ReminderRescheduleReceiver`, ['BOOT_COMPLETED', 'MY_PACKAGE_REPLACED', 'TIME_SET', 'TIMEZONE_CHANGED', 'USER_UNLOCKED'])}
    ${receiver(`${legacy}.TimedNotificationPublisher`)}
    ${receiver(`${legacy}.NotificationDismissReceiver`)}
    ${receiver(`${legacy}.LocalNotificationRestoreReceiver`, ['BOOT_COMPLETED', 'LOCKED_BOOT_COMPLETED', 'QUICKBOOT_POWERON'])}
    <receiver android:name="androidx.work.impl.diagnostics.DiagnosticsReceiver" android:exported="true" android:permission="android.permission.DUMP"/>
    <service android:name="androidx.work.impl.background.systemjob.SystemJobService" android:exported="true" android:permission="android.permission.BIND_JOB_SERVICE"/>
  </application>
</manifest>`;

const check = (xml, variant = 'release') => assertManifestPolicy(xml, { merged: true, variant });
test('synthetic manifests distinguish variant debuggability and protected AndroidX exports', () => {
  check(manifest);
  const debug = manifest.replace('<application ', '<application android:debuggable="true" ');
  check(debug, 'debug');
  assert.throws(() => check(debug), /debuggability/);
  assert.throws(() => check(manifest, 'debug'), /debuggability/);
});

test('synthetic manifest rejects permission, storage, upgrade and component policy regressions', () => {
  for (const [before, after, error] of [
    ['2005007', '2005006', /upgrade/],
    ['android:allowBackup="false"', 'android:allowBackup="true"', /allowBackup/],
    ['android:usesCleartextTraffic="false"', 'android:usesCleartextTraffic="true"', /usesCleartextTraffic/],
    ['@xml/update_paths', '@xml/file_paths', /resource/],
    ['REQUEST_INSTALL_PACKAGES', 'MANAGE_EXTERNAL_STORAGE', /Unexpected permission/],
    ['<queries>', '<uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM"/><queries>', /Unexpected permission/],
    ['<queries>', '<uses-permission-sdk-23 android:name="android.permission.USE_EXACT_ALARM"/><queries>', /alternate permission/],
    ['<queries>', '<queries><package android:name="other.app"/></queries><queries>', /one <queries>/],
    ['android.speech.RecognitionService', 'android.intent.action.VIEW', /RecognitionService/],
    ['TimedNotificationPublisher', 'OtherReceiver', /Unreviewed/],
    ['<service ', '<service android:name="androidx.room.MultiInstanceInvalidationService" android:exported="false" android:directBootAware="true"/><service ', /MultiInstanceInvalidationService: android:directBootAware/],
    ['<service ', '<service android:name="androidx.room.MultiInstanceInvalidationService" android:exported="false"/><service ', /Unreviewed/],
    ['<receiver ', '<receiver android:directBootAware="true" ', /ReminderReceiver: android:directBootAware/],
    ['DismissReceiver" android:exported="false"', 'DismissReceiver" android:exported="true"', /exported/],
    ['BIND_JOB_SERVICE', 'INTERNET', /android:permission/],
    ['android.permission.DUMP', 'android.permission.INTERNET', /android:permission/],
    ['</application>', '<activity-alias android:name=".Alias" android:exported="true"/></application>', /alternate entry point/],
  ]) assert.throws(() => check(manifest.replace(before, after)), error, `Reject ${after}`);
});
