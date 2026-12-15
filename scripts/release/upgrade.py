"""Exercise both production APKs from outside the app on a fresh CI emulator."""
import os
from pathlib import Path
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

source, signed, directory, mode = sys.argv[1:]
evidence = Path(directory)
package = 'com.aureus.moneytracking'
marker = {'legacy': 'aureusuji256', 'native': 'aureusujinative'}[mode]

if os.environ.get('GITHUB_ACTIONS') != 'true' or os.environ.get('ANDROID_SERIAL') != 'emulator-5554':
    raise RuntimeError('This test requires a dedicated CI emulator')


def adb(*args):
    return subprocess.check_output(['adb', *args], timeout=90)


def start():
    adb('shell', 'am', 'start', '-W', '-n', f'{package}/.MainActivity')


def stop():
    adb('shell', 'am', 'force-stop', package)


def capture(name):
    (evidence / f'{name}.png').write_bytes(adb('exec-out', 'screencap', '-p'))


def wait_for(label, *, tap=False):
    deadline = time.monotonic() + 60
    while time.monotonic() < deadline:
        # Never read the previous screen if UIAutomator cannot capture the new one.
        path = '/sdcard/aureus-window.xml'
        adb('shell', 'rm', '-f', path)
        result = adb('shell', 'uiautomator', 'dump', path)
        if b'dumped to' not in result:
            time.sleep(1)
            continue
        xml = adb('exec-out', 'cat', path)
        (evidence / 'current.xml').write_bytes(xml)
        for node in ET.fromstring(xml).iter('node'):
            if node.get('package') != package or node.get('enabled') != 'true':
                continue
            text = node.get('text', '') + '\n' + node.get('content-desc', '')
            if not re.search(label, text, re.IGNORECASE | re.MULTILINE):
                continue
            left, top, right, bottom = map(int, re.findall(r'-?\d+', node.get('bounds')))
            if left >= right or top >= bottom:
                continue
            if tap:
                adb('shell', 'input', 'tap', str((left + right) // 2), str((top + bottom) // 2))
            return
    raise RuntimeError(f'Expected visible Aureus control or text: {label}')


def prove_history(tab, name):
    wait_for(tab, tap=True)
    wait_for(marker)
    wait_for(r'12\.345\b')
    xml = (evidence / 'current.xml').read_bytes()
    if marker.lower().encode() not in xml.lower():
        raise RuntimeError('Missing seeded transaction on the history screen')
    (evidence / f'{name}.xml').write_bytes(xml)
    capture(name)


try:
    if mode == 'native':
        # End the completed legacy scenario before starting a separate native install.
        adb('uninstall', package)
    adb('install', source)
    start()
    if mode == 'native':
        wait_for(r'^Hanya di perangkat ini$', tap=True)
        wait_for(r'^Pengeluaran$', tap=True)
    wait_for(r'^Transportasi\b', tap=True)
    if mode == 'legacy':
        wait_for(r'Tutup formulir transaksi')
        # v2.5.6 focuses quick-amount. Enter advances to its description field.
        adb('shell', 'input', 'text', '12345')
        adb('shell', 'input', 'keyevent', 'KEYCODE_ENTER')
        adb('shell', 'input', 'text', marker)
        wait_for(r'^Simpan transaksi dari nominal\b', tap=True)
        tab = r'^Transaction$'
    else:
        for digit in '12345':
            wait_for(f'^{digit}$', tap=True)
        wait_for(r'^(Deskripsi opsional|Tambah catatan)$', tap=True)
        adb('shell', 'input', 'text', marker)
        wait_for(marker)
        wait_for(r'^Simpan$', tap=True)
        tab = r'^Riwayat$'
    prove_history(tab, f'{mode}-saved')
    stop()
    start()
    prove_history(tab, 'legacy-restarted' if mode == 'legacy' else 'native-restarted-before-upgrade')
    stop()

    # Keep the installed package and its data. A mismatched signature must fail.
    adb('install', '-r', signed)
    installed = adb('shell', 'dumpsys', 'package', package).decode()
    if not re.search(r'\bversionCode=' + re.escape(os.environ['VERSION_CODE']) + r'\b', installed):
        raise RuntimeError('Unexpected installed Android versionCode')
    for stage in ('native-migrated', 'native-restarted'):
        start()
        prove_history(r'^Riwayat$', stage)
        stop()
except Exception:
    capture('failure')
    raise
