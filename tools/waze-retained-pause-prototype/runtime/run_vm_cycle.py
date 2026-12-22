#!/usr/bin/env python3
"""Run the retained-pause instrumentation only on the dedicated emulator."""
import argparse
import json
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parent
ADB = ['/mnt/d/BYD-Waze-Windows-vm/sdk/platform-tools/adb.exe', '-P', '5041', '-s', 'emulator-5558']


def call(*args, timeout=30):
    result = subprocess.run(ADB + list(args), capture_output=True, text=True, timeout=timeout)
    if result.returncode:
        raise RuntimeError((args, result.returncode, result.stdout[-2000:], result.stderr[-2000:]))
    return result.stdout


def focus():
    return [line.strip() for line in call('shell', 'dumpsys', 'window').splitlines()
            if 'mCurrentFocus' in line or 'mFocusedApp' in line]


def run(name, window_ms, mode):
    output = ROOT / name
    output.mkdir(exist_ok=False)
    before = focus()
    if any('com.waze/' in line for line in before):
        raise RuntimeError('VM must already be on Home')
    (output / 'before.json').write_text(json.dumps({'focus': before}, indent=2))
    since = call('shell', "date '+%m-%d %H:%M:%S.000'").strip()
    with (output / 'logcat.txt').open('wb') as stream:
        logger = subprocess.Popen(ADB + ['logcat', '-v', 'threadtime', '-b', 'main', '-b', 'system', '-b', 'events', '-T', since],
                                  stdout=stream, stderr=subprocess.STDOUT)
        try:
            raw = call('shell', 'am', 'instrument', '-w', '-e', 'mode', mode, '-e', 'window_ms', str(window_ms),
                       'com.byd.wazepauseprobe/com.byd.wazepauseprobe.RetainedPauseProbe', timeout=150)
            (output / 'instrumentation.txt').write_text(raw)
        finally:
            logger.terminate()
            logger.wait(timeout=10)
    reports = [json.loads(line.split('=', 1)[1]) for line in raw.splitlines()
               if line.startswith('INSTRUMENTATION_RESULT: retained_pause_json=')]
    if len(reports) != 1:
        raise RuntimeError('Missing or duplicated instrumentation result')
    report = reports[0]
    (output / 'report.json').write_text(json.dumps(report, indent=2))
    after = focus()
    (output / 'after.json').write_text(json.dumps({'focus': after}, indent=2))
    logs = (output / 'logcat.txt').read_text(errors='replace').splitlines()
    errors = [line for line in logs if any(marker in line for marker in
              ('FATAL EXCEPTION', 'Fatal signal', 'VerifyError', 'ANR in com.waze'))]
    events = [line for line in logs if 'BYD_WazePause' in line or 'BYD_WazeWarmup' in line]
    ui = [line for line in logs if 'com.waze/' in line and any(marker in line for marker in
          ('wm_create_activity', 'am_create_activity', 'wm_resume_activity', 'am_resume_activity', 'START u0'))]
    expected = (not ui and len(report.get('phases', [])) == 4) if mode == 'vm-cycle' else (
        report.get('same_process_after_open') is True and report.get('returned_home') is True
        and len(report.get('phases', [])) == 2)
    passed = (report.get('completed') is True and report.get('marker_restored') is True
              and 'INSTRUMENTATION_CODE: 0' in raw and not errors and expected
              and not any('com.waze/' in line for line in after))
    summary = {'passed': passed, 'serial': 'emulator-5558', 'synthetic_navigation': True,
               'mode': mode, 'gpu_measured': False, 'instrumentation_cpu_included': True,
               'errors': errors, 'waze_activity_events': ui, 'events': events}
    (output / 'events.json').write_text(json.dumps(summary, indent=2))
    print(json.dumps(report, indent=2), flush=True)
    print(json.dumps({key: value for key, value in summary.items() if key != 'events'}, indent=2), flush=True)
    if not passed:
        raise RuntimeError('VM cycle failed; inspect retained evidence')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('name')
    parser.add_argument('--window-ms', type=int, default=8000)
    parser.add_argument('--mode', choices=('vm-cycle', 'vm-wake'), default='vm-cycle')
    args = parser.parse_args()
    if not re.fullmatch(r'[a-z0-9_-]+', args.name) or not 1000 <= args.window_ms <= 20000:
        parser.error('Use a unique simple name and a measurement window of 1000..20000 ms')
    run(args.name, args.window_ms, args.mode)
