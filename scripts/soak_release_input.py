"""Exercise the installed MortiseSpace Release with real PICO emulator eye-hand pointer events."""
import argparse
import csv
import hashlib
import json
from pathlib import Path
import re
import subprocess
import runpy
import time

PKG = 'com.bykite.mortisespace'
DEVICE = 'emulator-5680'


def run(*args):
    return subprocess.check_output(args, timeout=35, text=True, encoding='utf-8', errors='replace').strip()


def adb(*args):
    return run('adb', '-P', '5059', '-s', DEVICE, *args)


def check_lock(path):
    if path.name != '.emulator-5680.lock' or json.loads(path.read_text(encoding='utf-8-sig'))['owner'] != 'mortisespace':
        raise RuntimeError('Second emulator not reserved for MortiseSpace')


def main():
    parser = argparse.ArgumentParser()
    for key in ('apk', 'out', 'client', 'lock'):
        parser.add_argument('--' + key, required=True, type=Path)
    parser.add_argument('--seconds', type=int, default=1810)
    parser.add_argument('--instant',action='store_true',help='Send drag without an explicit gaze pre-roll')
    a = parser.parse_args()
    if a.seconds <= 0:
        parser.error('--seconds must be positive')
    check_lock(a.lock)
    apk = adb('shell', 'pm', 'path', PKG).removeprefix('package:')
    with a.apk.open('rb') as binary:
        digest = hashlib.file_digest(binary, 'sha256').hexdigest()
    if adb('shell', 'sha256sum', apk).split()[0] != digest:
        raise RuntimeError('Installed APK mismatch')
    sdk = runpy.run_path(str(a.client))
    pointer = sdk['Client'](port=20180)
    pid = adb('shell', 'pidof', PKG)
    if not pid.isdigit():
        raise RuntimeError('Start the app on the default trial first')
    a.out.mkdir(parents=True, exist_ok=False)

    def log(last=None):
        since = ['-T',last.split()[0]] if last else []
        return adb('logcat', '-d', *since, '--pid', pid, '-v', 'epoch', 'MortiseSpace:V', 'AndroidRuntime:E', '*:S')

    old = log()
    if 'startup_3window_ready' not in old or 'Debug receiver registered' in old:
        raise RuntimeError('Expected a ready Release process')
    marker = old.splitlines()[-1]
    # Calibrated on the default 36 mm corner, scale .925. Release, pull, return, re-lock, test the jam.
    paths = [
        ('z', .447, .466, .380, .492),
        ('x', .553, .466, .609, .488),
        ('x', .581, .478, .506, .448),
        ('z', .434, .470, .493, .445),
        ('x', .553, .466, .595, .483),
    ]
    start = time.monotonic()
    num = matches = missed = wrong = jams = snaps = 0
    host_failures = []
    pss = []
    next_shot = 0
    with (a.out/'cycles.csv').open('w', newline='') as f:
        writer = csv.writer(f)
        writer.writerow(['elapsed_s','pid','pss_mib','inputs','correct','missed','wrong','blocked','snap'])
        while time.monotonic()-start < a.seconds:
            check_lock(a.lock)
            if adb('shell','pidof',PKG) != pid:
                raise RuntimeError('Process restarted')
            for rail, x, y, end_x, end_y in paths:
                path = [dict(x=x,y=y,atMs=0),dict(x=end_x,y=end_y,atMs=850)]
                # The simulator rejects simultaneous actions. Hand off without a CLI restart between them.
                if not a.instant:
                    pointer.set_gaze(x,y,lease_ms=1500)
                    time.sleep(.55)
                    pointer.release_gaze()
                try:
                    pointer.drag('eye_hand','right',path,hold_before_ms=270,hold_after_ms=180,wait=True)
                except sdk['ClientError'] as error:
                    if error.kind != 'action_failed' or 'guest viewport changed' not in str(error):
                        raise
                    # Count the attempted partial gesture once, never retry it silently.
                    host_failures.append(num+1)
                    with (a.out/'host-errors.txt').open('a',encoding='utf-8') as failures:
                        failures.write(f'{num+1} {json.dumps(error.as_json())}\n')
                num += 1
                time.sleep(.65)
                current = log(marker)
                if marker not in current:
                    raise RuntimeError('Log continuity lost')
                delta = current.rsplit(marker,1)[-1]
                marker = current.splitlines()[-1]
                with (a.out/'events.txt').open('a',encoding='utf-8') as events:
                    events.write(f'\n{num} target={rail}'+delta)
                seen = re.findall(r'selectPart\(rail_([xz])\)', delta)
                if seen == [rail]:
                    matches += 1
                elif not seen:
                    missed += 1
                else:
                    wrong += 1
                jams += delta.count('cue=BLOCKED_THUD')
                snaps += delta.count('cue=SNAP_LOCK')
            mem = adb('shell','dumpsys','meminfo',PKG)
            pss.append(round(int(re.search(r'TOTAL PSS:\s+(\d+)',mem)[1])/1024,2))
            elapsed = round(time.monotonic()-start,2)
            row = [elapsed,pid,pss[-1],num,matches,missed,wrong,jams,snaps]
            writer.writerow(row)
            f.flush()
            if elapsed >= next_shot:
                shot = a.out / f'frame-{num}.png'
                shot.write_bytes(subprocess.check_output(['adb','-P','5059','-s',DEVICE,'exec-out','screencap','-p'],timeout=40))
                next_shot += a.seconds*.45
                print(row,flush=True)
    errors = adb('logcat','-b','events','-d','-v','brief','am_anr:I','am_crash:I','*:S')
    bad = [line for line in errors.splitlines() if PKG in line and pid in line]
    stable = adb('shell','pidof',PKG)==pid and not bad
    result = dict(seconds=elapsed,instant=a.instant,sha256=digest,pid=pid,stable=stable,errors=bad,inputs=num,
                  hostFailures=host_failures,matched=matches,missed=missed,unmatched=wrong,jams=jams,snaps=snaps,
                  pssMiB=dict(min=min(pss),max=max(pss),start=pss[0],end=pss[-1]))
    print(result,flush=True)
    (a.out/'summary.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
    if not stable or host_failures or matches != num or not jams or not snaps:
        raise SystemExit(1)


if __name__ == '__main__':
    main()
