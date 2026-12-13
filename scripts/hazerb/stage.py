#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Prepare only the disposable app tree of HAZERB_TEST=1 scripts/build-apk.sh."""
from pathlib import Path
import re
import shutil

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
APP = ROOT / "build/apk-hazerb/app"
JAVA = APP / "src/dev/hazerb/panel"
ID = "dev.hazerb.panel"
NAME = "Hazerb Lab"


def replace(path, old, new, expected=1):
    data = path.read_text(encoding="utf-8")
    if data.count(old) != expected:
        raise SystemExit(f"{path.name}: expected {expected} occurrence(s) of {old!r}; check test profile")
    path.write_text(data.replace(old, new), encoding="utf-8")


def stage():
    # Never edit app/, the stock kernel, its default port or guest-side service names.
    # copytree deliberately fails on an existing destination.
    shutil.copytree(ROOT / "app", APP)
    (APP / "src/dev/idroid").rename(APP / "src/dev/hazerb")
    for path in JAVA.glob("*.java"):
        replace(path, "package dev.idroid.panel;", f"package {ID};")
    replace(APP / "AndroidManifest.xml", "dev.idroid.panel", ID, 3)
    replace(APP / "AndroidManifest.xml", 'android:label="iDroid"', f'android:label="{NAME}"')
    replace(APP / "res/xml/shortcuts.xml", "dev.idroid.panel", ID, 2)
    replace(APP / "jni/display.c", "Java_dev_idroid_panel_DisplayLink_", "Java_dev_hazerb_panel_DisplayLink_", 6)
    for filename, count in [("DownloadService", 2), ("GuestQuickActions", 1), ("Installer", 1),
                            ("LogProvider", 1), ("Gpu", 1)]:
        replace(JAVA / (filename + ".java"), "dev.idroid.panel.", ID + ".", count)

    # Kernel.boot checks for a live guest before picking a free port. Keep this profile
    # outside the stock panel/audio range, explicitly telling the shared binary the port.
    # An explicit --panel-port (including 0) in this profile's ikernel.args still wins.
    replace(JAVA / "PanelLink.java", "int PORT = 27042;", "int PORT = 27142;")
    replace(JAVA / "Kernel.java", "if (override == null && port != PanelLink.PORT) {", "if (override == null) {")

    # Never suggest an official APK as an update for this independently signed build.
    replace(JAVA / "UpdateCheck.java", '"tiann/iDroid"', '"hazerbvisor/iDroid-hazerb"')
    for filename in ("MainActivity.java", "SetupActivity.java"):
        replace(JAVA / filename, "UpdateCheck.onLaunch(this);", "// No automatic check for test builds.")
    replace(JAVA / "SettingsActivity.java", 'label(head, "iDroid",', f'label(head, "{NAME}",')
    replace(JAVA / "SettingsActivity.java", '"- iDroid: "', f'"- {NAME}: "')
    replace(JAVA / "ExitReport.java", 'return "iDroid "', f'return "{NAME} "')
    for path in (APP / "res").glob("values*/*.xml"):
        # The guest companion really is iDroid Clip. Preserve that name and the
        # upstream trademark attribution, URLs and actual Android package references.
        lines = path.read_text(encoding="utf-8").splitlines(keepends=True)
        for idx, line in enumerate(lines):
            if '<string name="' in line and 'name="about_trademark"' not in line:
                lines[idx] = re.sub(r"(?<![/\w])iDroid(?! Clip|\w)", NAME, line)
        path.write_text("".join(lines), encoding="utf-8")
    shutil.copyfile(HERE / "BootAnimation.java", JAVA / "BootAnimation.java")
    # Folded H, also used by the boot animation. No upstream picture in either layer.
    for layer in ("foreground", "monochrome"):
        left, right = ("#50E7C5", "#8C99FF") if layer == "foreground" else ("#FFFFFF", "#FFFFFF")
        (APP / f"res/drawable/ic_launcher_{layer}.xml").write_text(f"""\
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="{left}" android:pathData="M38,34H50L42,74H30Z"/>
    <path android:fillColor="{right}" android:pathData="M66,34H78L70,74H58Z"/>
    <path android:fillColor="#FFFFFF" android:pathData="M48,49H64L62,59H46Z"/>
</vector>
""", encoding="utf-8")
    # New app endpoints must be considered explicitly before shipping another test APK.
    for path in APP.rglob("*"):
        if path.suffix in (".java", ".xml", ".c", ".h"):
            if re.search(rb"dev[./_]idroid[./_]panel", path.read_bytes()):
                raise SystemExit(f"{path}: stock app identity remains in test staging")


if __name__ == "__main__":
    stage()
