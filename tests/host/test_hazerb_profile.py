#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Check profile isolation with no SDK, keys or firmware."""
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
ANDROID = "{http://schemas.android.com/apk/res/android}"


def check():
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        shutil.copytree(ROOT / "scripts/hazerb", root / "scripts/hazerb")
        shutil.copytree(ROOT / "app", root / "app")
        subprocess.run([sys.executable, str(root / "scripts/hazerb/stage.py")], check=True)
        for path in (ROOT / "app").rglob("*"):
            if path.is_file():
                assert path.read_bytes() == (root / path.relative_to(ROOT)).read_bytes(), path

        app = root / "build/apk-hazerb/app"
        src = app / "src/dev/hazerb/panel"
        manifest = ET.parse(app / "AndroidManifest.xml").getroot()
        assert manifest.get("package") == "dev.hazerb.panel"
        assert manifest.find("application").get(ANDROID + "label") == "Hazerb Lab"
        assert manifest.find("application/provider").get(ANDROID + "authorities") == "dev.hazerb.panel.logs"
        intent = ET.parse(app / "res/xml/shortcuts.xml").find("shortcut/intent")
        assert intent.get(ANDROID + "targetPackage") == "dev.hazerb.panel"
        assert intent.get(ANDROID + "targetClass") == "dev.hazerb.panel.SettingsActivity"
        assert '"@dev.hazerb.panel.gpu"' in (src / "Gpu.java").read_text()
        assert '"dev.hazerb.panel.logs"' in (src / "LogProvider.java").read_text()
        assert "int PORT = 27142;" in (src / "PanelLink.java").read_text()
        assert 'if (override == null) {\n            cmd.add("--panel-port");' in (src / "Kernel.java").read_text()
        assert "iDroidAudio.driver" in (src / "GuestFiles.java").read_text()
        assert "iDroidInbox" in (src / "InstallJobs.java").read_text()
        methods = set(re.findall(r"native \S+ (\w+)\(", (src / "DisplayLink.java").read_text()))
        hooks = set(re.findall(r"Java_dev_hazerb_panel_DisplayLink_(\w+)\(", (app / "jni/display.c").read_text()))
        assert methods and methods == hooks
    print("Hazerb Lab: isolated Android profile passed")


if __name__ == "__main__":
    check()
