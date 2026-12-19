#!/usr/bin/env node
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const resources = 'android/app/src/main/res';
const read = async (relativePath) => (await readFile(path.join(root, relativePath), 'utf8')).replace(/<!--[\s\S]*?-->/g, '');
const notificationIcon = `${resources}/drawable-v24/ic_launcher_foreground.xml`;
const appIcon = `${resources}/drawable/awan_aureus.xml`;
const [strings, styles, night, api27Styles, background, notification, inApp, adaptive, round] = await Promise.all([
  read(`${resources}/values/strings.xml`), read(`${resources}/values/styles.xml`), read(`${resources}/values-night/styles.xml`),
  read(`${resources}/values-v27/styles.xml`), read(`${resources}/values/ic_launcher_background.xml`),
  read(notificationIcon), read(appIcon),
  read(`${resources}/mipmap-anydpi-v26/ic_launcher.xml`), read(`${resources}/mipmap-anydpi-v26/ic_launcher_round.xml`),
]);
assert.match(strings, /<string name="app_name">Aureus<\/string>/);
assert.match(strings, /<string name="title_activity_main">Aureus<\/string>/);
assert.match(styles, /<color name="launch_background">#F7F5EF<\/color>/i);
assert.match(night, /<color name="launch_background">#0D110E<\/color>/i);
for (const source of [styles, night]) {
  assert.match(source, /<style name="AppTheme" parent="android:style\/Theme\.Material(?:\.Light)?\.NoActionBar">/);
  assert.match(source, /<item name="android:windowBackground">@color\/launch_background<\/item>/);
  assert.doesNotMatch(source, /android:windowLayoutInDisplayCutoutMode/, 'Cutout attributes do not belong in API 24 styles');
}
assert.match(styles, /<item name="android:navigationBarColor">#0D110E<\/item>/);
assert.doesNotMatch(night, /AppTheme\.NoActionBar|ic_launcher_background/, 'Night mode must inherit the same navy launch');
const transparent = await read(`${resources}/drawable/splash_transparent.xml`);
assert.match(transparent, /<shape\b[^>]*android:shape="rectangle">/);
assert.match(transparent, /<size android:width="288dp" android:height="288dp"\s*\/>/);
assert.match(transparent, /<solid android:color="@android:color\/transparent"\s*\/>/);
assert.doesNotMatch(transparent, /<stroke|<gradient|android:tint/, 'The system splash icon must stay invisible');
for (const source of [styles, api27Styles]) {
  const post = source.match(/<style name="AppTheme\.NoActionBar" parent="AppTheme">([\s\S]*?)<\/style>/);
  assert.ok(post, 'The activity must inherit AppTheme');
  assert.match(post[1], /<item name="android:windowBackground">@color\/ic_launcher_background<\/item>/);
  const launch = source.match(/<style name="AppTheme\.NoActionBarLaunch" parent="Theme\.SplashScreen">([\s\S]*?)<\/style>/);
  assert.ok(launch, 'Use the system splash without an icon background');
  const items = Array.from(launch[1].matchAll(/<item name="([^"]+)">([^<]+)<\/item>/g), ([, name, value]) => [name, value]);
  assert.deepEqual(Object.fromEntries(items), {
    windowSplashScreenBackground: '@color/ic_launcher_background',
    windowSplashScreenAnimatedIcon: '@drawable/splash_transparent',
    postSplashScreenTheme: '@style/AppTheme.NoActionBar',
    'android:windowBackground': '@color/ic_launcher_background',
    'android:statusBarColor': '@color/ic_launcher_background',
    'android:windowLightStatusBar': 'false',
    'android:navigationBarColor': '@color/ic_launcher_background',
    ...(source === api27Styles && { 'android:windowLightNavigationBar': 'false' }),
  }, 'Only Compose draws the Coin Toss logo on navy');
  assert.doesNotMatch(source, /Theme\.AppCompat|lovable|#26a69a|#646cff|#61dafb/i, 'Native launch themes must not require the retired web host');
}
assert.match(background, /<color name="ic_launcher_background">#132D40<\/color>/);
for (const source of [adaptive, round]) {
  assert.match(source, /<background android:drawable="@color\/ic_launcher_background"\s*\/>/);
  assert.match(source, /<foreground android:drawable="@mipmap\/ic_launcher_foreground"\s*\/>/);
}
assert.match(notification, /android:fillColor="#FFFFFF"/);
assert.equal([...notification.matchAll(/<path\b/g)].length, 1, 'Notifications use a single white silhouette');
assert.doesNotMatch(notification, /M66\.94,46\.02/, 'Do not restore the default Android artwork');
assert.deepEqual(
  Array.from(inApp.matchAll(/android:fillColor="([^"]+)"/g), ([, color]) => color),
  ['#132D40', '#8FC9FC', '#F29831', '#FFCA41', '#8FC9FC', '#F29831', '#FFE8A5'],
  'The in-app icon uses the six Jenjang pieces on navy',
);

// Pin the original Takaran F A (Jenjang) SVG separately from the exported artwork.
const source = await readFile(path.join(root, 'public/brand/aureus-app-icon.svg'));
assert.equal(createHash('sha256').update(source).digest('hex'), '284434ba2aa2b2e0b0841c6d6c56c00d4596f7eb3787822264998c8b8cca34c3', 'Jenjang source SVG changed');
const artwork = [
  `${resources}/drawable/splash.png`, notificationIcon, appIcon,
  'public/brand/aureus-app-icon-1024.png', 'public/brand/aureus-mark.svg',
];
for (const density of ['mdpi', 'hdpi', 'xhdpi', 'xxhdpi', 'xxxhdpi']) {
  artwork.push(`${resources}/drawable-land-${density}/splash.png`, `${resources}/drawable-port-${density}/splash.png`);
  for (const icon of ['ic_launcher', 'ic_launcher_round', 'ic_launcher_foreground']) {
    artwork.push(`${resources}/mipmap-${density}/${icon}.png`);
  }
}
const digest = createHash('sha256');
for (const file of artwork.sort()) digest.update(await readFile(path.join(root, file)));
assert.equal(digest.digest('hex'), '81df4b84f19719bfeaf63871a49e88688eb9dd9fb1c1b6886251a729ac0796c4', 'Jenjang artwork changed');
const design = 'android/app/src/main/java/com/aureus/moneytracking/ui/design';
assert.match(await read(`${design}/Rows.kt`), /if \(showLogo\)\s*\{\s*AwanArt\("aureus",/, 'Show the Aureus icon in the native header');
assert.match(await read(`${design}/AwanArt.kt`), /"aureus" to R\.drawable\.awan_aureus\b/, 'Use the full-color in-app icon');
const theme = await read(`${design}/Theme.kt`);
for (const color of ['F7F5EF', '0D110E', 'D7DF70']) {
  assert.match(theme, new RegExp(`0xFF${color}`, 'i'), `Native palette retains #${color}`);
}
assert.doesNotMatch(theme, /downloadable|googlefonts|Brush\.linearGradient|Brush\.radialGradient/);
console.log('Aureus native name, launch artwork, themes, and Compose palette policies passed.');
