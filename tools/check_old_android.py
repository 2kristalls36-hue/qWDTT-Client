#!/usr/bin/env python3
"""Looks through a release APK for classes newer than the oldest Android the app runs on.

    tools/check_old_android.py <apk> <api-versions.xml> <dexdump>

Android before 11 loads a class at a cast even when the value is null. A lambda that keeps
a value of such a class is cast at its very start, before any check of the version, so the
app closes there with NoClassDefFoundError (1.5.1 and 1.6.0 on Android 10: RuntimeShader).
Tests do not see it: they run the code before R8, on a new Android.

Such casts are refused, except in the tiny methods R8 itself moves them to: those are called
only from code behind a check of the version.
"""
import re
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET
import zipfile

MIN_SDK = 26
# Longer than «cast and return»: not one of R8's own.
OUTLINE_UNITS = 6
# AndroidX casts to these itself, in classes it loads only on an Android that has them.
ANDROIDX = {
    "Landroid/app/LocaleManager;",
    "Landroid/graphics/RenderNode;",
    "Landroid/view/ScrollCaptureSession;",
    "Landroid/window/OnBackInvokedCallback;",
    "Landroid/window/OnBackInvokedDispatcher;",
}


def newer_classes(path):
    return {
        "L" + c.get("name") + ";": int(c.get("since", "1").split(".")[0])
        for c in ET.parse(path).getroot().iter("class")
        if int(c.get("since", "1").split(".")[0]) > MIN_SDK
    }


def main(apk, versions, dexdump):
    newer = newer_classes(versions)
    if "Landroid/graphics/RuntimeShader;" not in newer:
        sys.exit("The list of Android classes was not read")
    found, casts, size, method = [], 0, 0, ""
    with tempfile.TemporaryDirectory() as tmp, zipfile.ZipFile(apk) as z:
        for name in z.namelist():
            if not re.fullmatch(r"classes\d*\.dex", name):
                continue
            out = subprocess.run([dexdump, "-d", z.extract(name, tmp)], capture_output=True, text=True, errors="replace", check=True).stdout
            for line in out.splitlines():
                if "insns size" in line:
                    size = int(line.split(":")[1].split()[0])
                elif re.search(r"\|\[[0-9a-f]+\] ", line):
                    method = line.split("] ", 1)[1]
                elif ": check-cast" in line or ": instance-of" in line:
                    casts += 1
                    m = re.search(r"(L[\w/$]+;) // type@", line)
                    if m and m.group(1) in newer and m.group(1) not in ANDROIDX and size > OUTLINE_UNITS:
                        found.append(f"{method}: {m.group(1)} is there from API {newer[m.group(1)]}")
    if not casts:
        sys.exit("No code was read from the APK")
    for f in found:
        print(f)
    print(f"{casts} casts, {len(found)} to classes newer than API {MIN_SDK}")
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main(*sys.argv[1:]))
