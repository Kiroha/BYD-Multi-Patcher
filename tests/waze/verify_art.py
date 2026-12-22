#!/usr/bin/env python3
"""Verify supplied Waze APK bytecode with Android ART, without installing or launching it.

Requires an already accessible Android device/emulator with dex2oat. Each input is
compiled in a newly owned temporary directory; no app data or system settings change.
Soft API-resolution failures are retained separately from hard verifier rejections.
"""
import argparse
import json
from pathlib import Path
import re
import shlex
import subprocess
import tempfile
import time


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apks", nargs="+", type=Path)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--timeout", type=int, default=900)
    args = parser.parse_args()
    for apk in args.apks:
        if not apk.is_file():
            parser.error("Missing APK: " + str(apk))
    args.output.mkdir(parents=True, exist_ok=True)
    adb = [args.adb, "-s", args.serial]

    def call(*command, **kwargs):
        return subprocess.run(adb + list(command), check=True, timeout=60,
                              stdout=subprocess.PIPE, stderr=subprocess.STDOUT, **kwargs).stdout

    identity = {key: call("shell", "getprop", key).decode().strip() for key in
                ("ro.build.fingerprint", "ro.build.version.sdk", "ro.product.cpu.abi")}
    remote = call("shell", "mktemp", "-d", "/data/local/tmp/byd-waze-art.XXXXXX").decode().strip()
    if not re.fullmatch(r"/data/local/tmp/byd-waze-art\.[A-Za-z0-9]{6}", remote):
        raise RuntimeError("Unexpected temporary directory; refusing remote cleanup: " + remote)
    reports = []
    try:
        for index, apk in enumerate(args.apks):
            remote_apk = remote + "/input.apk"
            call("push", str(apk.resolve()), remote_apk)
            with tempfile.TemporaryFile() as captured:
                logger = subprocess.Popen(adb + ["logcat", "-v", "threadtime", "-T", "1", "-s", "dex2oat"],
                                          stdout=captured, stderr=subprocess.STDOUT)
                try:
                    # Only the shell becomes dex2oat; record its actual Android PID.
                    command = ["dex2oat", "--dex-file=" + remote_apk,
                               "--oat-file=" + remote + "/verified.oat", "--compiler-filter=verify",
                               "--runtime-arg", "-Xmx512m", "--runtime-arg", "-verbose:verifier", "-j2"]
                    shell = 'echo ART_VERIFY_PID=$$; exec ' + shlex.join(command)
                    result = subprocess.run(adb + ["shell", shell], stdout=subprocess.PIPE,
                                            stderr=subprocess.STDOUT, timeout=args.timeout)
                    time.sleep(0.3)
                finally:
                    logger.terminate()
                    logger.wait(timeout=10)
                captured.seek(0)
                logs = captured.read().decode("utf-8", errors="replace")
            stdout = result.stdout.decode("utf-8", errors="replace")
            match = re.search(r"ART_VERIFY_PID=(\d+)", stdout)
            if not match:
                raise RuntimeError("ART process PID was not recorded: " + stdout)
            pid = match.group(1)
            lines = [line for line in logs.splitlines()
                     if re.match(r"\d\d-\d\d\s+\S+\s+" + pid + r"\s+\d+\s", line)]
            filtered = "\n".join(lines) + "\n"
            prefix = args.output / (str(index) + "-" + apk.stem)
            Path(str(prefix) + ".log").write_text(filtered)
            Path(str(prefix) + ".stdout").write_text(stdout)
            rejected = [line for line in lines if re.search(
                r"Verification error in|Rejecting class|hard verifier|failed to verify|Verification failed on class|Verifier rejected class|VerifyError", line, re.I)]
            complete = any("dex2oat took" in line for line in lines)
            report = {"apk": str(apk.resolve()), "exit_code": result.returncode,
                      "complete": complete, "hard_errors": rejected,
                      "pass": result.returncode == 0 and complete and not rejected}
            reports.append(report)
            print(json.dumps(report), flush=True)
    finally:
        # The directory was freshly created by this invocation and checked above.
        call("shell", "rm", "-rf", remote)
    (args.output / "art-report.json").write_text(json.dumps(
        {"runtime": identity, "scope": "ART verification only; no app installation or launch",
         "results": reports}, indent=2) + "\n")
    return 0 if all(report["pass"] for report in reports) else 1


if __name__ == "__main__":
    raise SystemExit(main())
