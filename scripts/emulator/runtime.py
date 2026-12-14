"""Run the installed AndroidJUnitRunner tests on the disposable CI emulator."""
import os
from pathlib import Path
import re
import subprocess
import sys
import time

PACKAGE = 'com.aureus.moneytracking'
RUNNER = f'{PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner'
SHOTS = f'/sdcard/Android/data/{PACKAGE}/files/evidence'
APK_DIR = Path('android/app/build/outputs/apk')


def adb(*args, timeout=45):
    return subprocess.check_output(['adb', *args], timeout=timeout)


def shell(*args):
    return adb('shell', *args).decode().strip()


def check_result(output):
    # am can exit 0 after a crash, ignored test, failed assertion or empty selection.
    codes = re.findall(r'^INSTRUMENTATION_STATUS_CODE: (-?\d+)$', output, re.M)
    count = codes.count('0')
    totals = set(re.findall(r'^INSTRUMENTATION_STATUS: numtests=(\d+)$', output, re.M))
    if (not count or codes.count('1') != count or any(code.startswith('-') for code in codes)
            or totals != {str(count)} or not re.search(rf'^OK \({count} tests?\)$', output, re.M)
            or not output.rstrip().endswith('INSTRUMENTATION_CODE: -1')):
        raise RuntimeError('AndroidJUnitRunner did not report a complete, passing test run')


def configure(directory, size, night, font):
    shell('wm', 'size', size)
    shell('cmd', 'uimode', 'night', 'yes' if night else 'no')
    shell('settings', 'put', 'system', 'font_scale', font)
    mode = '-night-' if night else '-notnight-'
    for _ in range(15):
        config = shell('am', 'get-config')
        # Settings can reflect the requested scale before Android applies it to apps.
        applied = shell('dumpsys activity processes | grep mGlobalConfiguration:')
        dimensions = shell('wm', 'size')
        (directory / 'configuration.txt').write_text(f'{config}\n{dimensions}\n{applied}\n')
        if ('en-rUS' in config and mode in config and '-xhdpi-' in config
                and dimensions.endswith(size) and f'mGlobalConfiguration: {{{font} ' in applied):
            return
        time.sleep(1)
    raise RuntimeError(f'Emulator did not apply {size}, {mode}, font {font}, English US')


def cold_start(directory):
    output = shell('am', 'start', '-W', '-n', f'{PACKAGE}/.MainActivity')
    (directory / 'launch.txt').write_text(output)
    print(output)
    time.sleep(3)
    (directory / 'launch.png').write_bytes(adb('exec-out', 'screencap', '-p'))
    activities = shell('dumpsys', 'activity', 'activities')
    (directory / 'launch-activities.txt').write_text(activities)
    if ('Status: ok' not in output or 'LaunchState: COLD' not in output
            or not re.search(r'ResumedActivity.*com\.aureus\.moneytracking/\.MainActivity', activities)
            or not shell('pidof', PACKAGE)):
        raise RuntimeError('Cold start failed or MainActivity did not stay in the foreground')


def instrument(directory, selector, required=()):
    if required:
        shell('rm', '-rf', SHOTS)
    result = directory / 'instrumentation.txt'
    try:
        with result.open('wb') as stream:
            subprocess.run(['adb', 'shell', 'am', 'instrument', '-w', '-r', '-e', 'class',
                            f'{PACKAGE}.{selector}', RUNNER], stdout=stream, stderr=subprocess.STDOUT,
                           timeout=300, check=True)
    finally:
        output = result.read_text(errors='replace')
        print(output)
        # Pull partial galleries and upgrade frames even when instrumentation failed.
        if required or shell(f'if [ -d {SHOTS} ]; then echo present; fi') == 'present':
            adb('pull', f'{SHOTS}/.', str(directory), timeout=90)
    check_result(output)
    for name in required:
        if not (directory / name).read_bytes().startswith(b'\x89PNG\r\n\x1a\n'):
            raise RuntimeError(f'Missing or invalid screenshot: {name}')


def main():
    if os.getenv('RUNNER_ENVIRONMENT') != 'github-hosted' or os.getenv('ANDROID_SERIAL') != 'emulator-5554':
        sys.exit('Only run on the dedicated GitHub Actions emulator')
    evidence = Path(os.environ['EVIDENCE'])
    adb('install', str(APK_DIR / 'debug/app-debug.apk'), timeout=120)
    adb('install', '-t', str(APK_DIR / 'androidTest/debug/app-debug-androidTest.apk'), timeout=120)
    failures = []

    def run(name, selector, *, clear=True, size='824x1830', night=False, font='1.0', required=()):
        directory = evidence / name
        directory.mkdir()
        print(f'::group::{name}: {selector}')
        try:
            shell('am', 'force-stop', PACKAGE)
            if clear and shell('pm', 'clear', PACKAGE) != 'Success':
                raise RuntimeError('Failed to clear the fresh test data')
            if name == 'reminders':
                shell('pm', 'grant', PACKAGE, 'android.permission.POST_NOTIFICATIONS')
            if name == 'launch':
                cold_start(directory)
            if required:
                configure(directory, size, night, font)
            instrument(directory, selector, required)
        except (OSError, subprocess.SubprocessError, RuntimeError) as error:
            failures.append(name)
            print(f'::error::{name}: {error}')
            (directory / 'failure.txt').write_text(str(error))
            with (directory / 'failure.png').open('wb') as stream:
                subprocess.run(['timeout', '15', 'adb', 'exec-out', 'screencap', '-p'], stdout=stream)
        finally:
            print('::endgroup::')

    run('launch', 'AppLaunchInstrumentedTest', clear=False)
    run('migration', 'migration.LegacyWebStorageReaderTest')
    run('backup', 'platform.BackupFilesInstrumentedTest')
    run('updater', 'update.UpdaterAndroidTest')
    run('core', 'AureusRuntimeTest#coreFlows', required=('empty.png',))
    # Preserve the core transactions, but restart the process before every capture.
    for dp, size in [('412x915', '824x1830'), ('320x640', '640x1280')]:
        for mode in ['day', 'night']:
            for font in ['1.0', '1.5']:
                run(f'{dp}-{mode}-{font}', 'AureusRuntimeTest#screenshots', clear=False,
                    size=size, night=mode == 'night', font=font,
                    required=('home.png', 'keyboard.png', 'back.png'))

    # Only the reminder test gets a runtime permission, after the fresh UI flows.
    configure(evidence, '824x1830', False, '1.0')
    run('reminders', 'platform.ReminderPlatformTest')

    # Independent gallery: one normal portrait run per destination group, not the 8-case matrix.
    # Run after the existing gates and clear EACH profile, including after a failed core flow.
    for method in ['primary', 'emptyDestinations', 'entry', 'voiceDenial', 'history',
                   'favoritesAndReport', 'accountsAndBudgets', 'subscriptions',
                   'settingsDetails', 'backupPreview']:
        run(f'gallery-day-{method}', f'AureusGalleryTest#{method}', required=(
            {'primary': 'home-populated.png', 'emptyDestinations': 'home-empty.png',
             'entry': 'entry-new.png', 'voiceDenial': 'voice-denied.png',
             'history': 'history-detail.png', 'favoritesAndReport': 'favorite-draft.png',
             'accountsAndBudgets': 'account-add.png', 'subscriptions': 'subscription-add.png',
             'settingsDetails': 'theme-picker.png', 'backupPreview': 'backup.png'}[method],))
    for method, frame in [('primary', 'home-populated.png'), ('emptyDestinations', 'home-empty.png')]:
        run(f'gallery-night-{method}', f'AureusGalleryTest#{method}', night=True, required=(frame,))

    # End the fresh suite before installing the old APK. Never reset an upgrade.
    adb('uninstall', f'{PACKAGE}.test')
    adb('uninstall', PACKAGE)
    if failures:
        sys.exit('Failed emulator cases: ' + ', '.join(failures))


if __name__ == '__main__':
    main()
