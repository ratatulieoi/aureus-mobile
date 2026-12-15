#!/usr/bin/env node
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const resources = 'android/app/src/main/res';
const read = async (relativePath) => (await readFile(path.join(root, relativePath), 'utf8')).replace(/<!--[\s\S]*?-->/g, '');
const [strings, styles, night, api27Styles, background, foreground, adaptive, round] = await Promise.all([
  read(`${resources}/values/strings.xml`), read(`${resources}/values/styles.xml`), read(`${resources}/values-night/styles.xml`),
  read(`${resources}/values-v27/styles.xml`), read(`${resources}/values/ic_launcher_background.xml`),
  read(`${resources}/drawable-v24/ic_launcher_foreground.xml`),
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
for (const source of [styles, api27Styles]) {
  assert.match(source, /<style name="AppTheme\.NoActionBar"/);
  assert.match(source, /<style name="AppTheme\.NoActionBarLaunch" parent="Theme\.SplashScreen\.IconBackground">/);
  assert.match(source, /<item name="postSplashScreenTheme">@style\/AppTheme\.NoActionBar<\/item>/);
  assert.match(source, /<item name="windowSplashScreenBackground">@color\/launch_background<\/item>/);
  assert.match(source, /<item name="windowSplashScreenIconBackgroundColor">@color\/ic_launcher_background<\/item>/);
  assert.match(source, /<item name="windowSplashScreenAnimatedIcon">@mipmap\/ic_launcher_foreground<\/item>/);
  assert.doesNotMatch(source, /Theme\.AppCompat|lovable|#26a69a|#646cff|#61dafb/i, 'Native launch themes must not require the retired web host');
}
assert.match(background, /<color name="ic_launcher_background">#0D110E<\/color>/);
for (const source of [adaptive, round]) {
  assert.match(source, /<background android:drawable="@color\/ic_launcher_background"\s*\/>/);
  assert.match(source, /<foreground android:drawable="@mipmap\/ic_launcher_foreground"\s*\/>/);
}
assert.match(foreground, /android:fillColor="#D7DF70"/);
assert.equal([...foreground.matchAll(/<path\b/g)].length, 3, 'The existing Aureus mark has three pieces');
assert.doesNotMatch(foreground, /M66\.94,46\.02/, 'Do not restore the default Android artwork');
// Pinned to the 26 raster assets and three-part vector shipped in v2.5.6.
const artwork = ['drawable/splash.png', 'drawable-v24/ic_launcher_foreground.xml'];
for (const density of ['mdpi', 'hdpi', 'xhdpi', 'xxhdpi', 'xxxhdpi']) {
  artwork.push(`drawable-land-${density}/splash.png`, `drawable-port-${density}/splash.png`);
  for (const icon of ['ic_launcher', 'ic_launcher_round', 'ic_launcher_foreground']) {
    artwork.push(`mipmap-${density}/${icon}.png`);
  }
}
const digest = createHash('sha256');
for (const file of artwork.sort()) digest.update(await readFile(path.join(root, resources, file)));
assert.equal(digest.digest('hex'), '8f6b2027168d10ebd125a4b75ab63c7fa13d8289a7fc2ccf1a6ed6f8f1d93912', 'Aureus launcher or splash art changed');
const design = 'android/app/src/main/java/com/aureus/moneytracking/ui/design';
assert.match(await read(`${design}/Rows.kt`), /painterResource\(R\.mipmap\.ic_launcher_foreground\)/, 'Show the launcher artwork in the native header');
const theme = await read(`${design}/Theme.kt`);
for (const color of ['F7F5EF', '0D110E', 'D7DF70']) {
  assert.match(theme, new RegExp(`0xFF${color}`, 'i'), `Native palette retains #${color}`);
}
assert.doesNotMatch(theme, /downloadable|googlefonts|Brush\.linearGradient|Brush\.radialGradient/);
console.log('Aureus native name, launch artwork, themes, and Compose palette policies passed.');
