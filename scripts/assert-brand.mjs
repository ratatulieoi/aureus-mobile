#!/usr/bin/env node
import assert from 'node:assert/strict';
import { readFile, stat } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const resources = 'android/app/src/main/res';
const read = (relativePath) => readFile(path.join(root, relativePath), 'utf8');
const [strings, styles, api27Styles, background, foreground, adaptive, round] = await Promise.all([
  read(`${resources}/values/strings.xml`), read(`${resources}/values/styles.xml`),
  read(`${resources}/values-v27/styles.xml`), read(`${resources}/values/ic_launcher_background.xml`),
  read(`${resources}/drawable-v24/ic_launcher_foreground.xml`),
  read(`${resources}/mipmap-anydpi-v26/ic_launcher.xml`), read(`${resources}/mipmap-anydpi-v26/ic_launcher_round.xml`),
]);
assert.match(strings, /<string name="app_name">Aureus<\/string>/);
assert.match(strings, /<string name="title_activity_main">Aureus<\/string>/);
assert.match(styles, /<style name="AppTheme" parent="android:style\/Theme\.Material(?:\.Light)?\.NoActionBar">/);
assert.match(styles, /<item name="android:windowBackground">#F3F0E9<\/item>/);
for (const source of [styles, api27Styles]) {
  assert.match(source, /<style name="AppTheme\.NoActionBar"/);
  assert.match(source, /<style name="AppTheme\.NoActionBarLaunch" parent="Theme\.SplashScreen">/);
  assert.match(source, /<item name="postSplashScreenTheme">@style\/AppTheme\.NoActionBar<\/item>/);
  assert.match(source, /<item name="windowSplashScreenBackground">@color\/ic_launcher_background<\/item>/);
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
const rasterDirectories = ['drawable'];
for (const density of ['mdpi', 'hdpi', 'xhdpi', 'xxhdpi', 'xxxhdpi']) {
  rasterDirectories.push(`mipmap-${density}`, `drawable-land-${density}`, `drawable-port-${density}`);
}
for (const directory of rasterDirectories) {
  const names = directory.startsWith('mipmap-') ? ['ic_launcher.png', 'ic_launcher_round.png', 'ic_launcher_foreground.png'] : ['splash.png'];
  for (const name of names) {
    const file = await stat(path.join(root, resources, directory, name));
    assert.ok(file.size > 100, `${directory}/${name} must retain rendered Aureus artwork`);
  }
}
const theme = await read('android/app/src/main/java/com/aureus/moneytracking/ui/AureusTheme.kt');
for (const color of ['F3F0E9', '141916', '285AA8', 'A9C8FF']) {
  assert.match(theme, new RegExp(`0xFF${color}`, 'i'), `Native palette retains #${color}`);
}
assert.doesNotMatch(theme, /downloadable|googlefonts|Brush\.linearGradient|Brush\.radialGradient/);
console.log('Aureus native name, launch artwork, themes, and Compose palette policies passed.');
