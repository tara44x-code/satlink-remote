"""Online auto-update for the Windows program (2.4.0).

Checks the latest GitHub release of tara44x-code/satlink-remote. When a newer version
is published, downloads the Windows zip for this PC's architecture, and replaces the
program files with a small batch script after the program exits. Settings are kept:
they live in %USERPROFILE%\\.satlink_remote_pro, and existing .json files are not overwritten.
"""
import json
import os
import re
import struct
import subprocess
import sys
import tempfile
import urllib.request
import zipfile

REPO = "tara44x-code/satlink-remote"
RELEASES_URL = f"https://api.github.com/repos/{REPO}/releases?per_page=10"
UA = {"User-Agent": "SatLinkRemotePRO-Updater", "Accept": "application/vnd.github+json"}


def version_tuple(text: str):
    nums = re.findall(r"\d+", str(text or ""))
    return tuple(int(n) for n in nums[:3]) + (0,) * (3 - len(nums[:3]))


def arch() -> str:
    return "x64" if struct.calcsize("P") * 8 == 64 else "x86"


def can_self_update() -> bool:
    return sys.platform.startswith("win") and getattr(sys, "frozen", False)


def check_latest(current_version: str, timeout=10):
    """Returns (tag, download_url, notes) when a newer release exists, otherwise None."""
    # list (not /latest) so releases marked "Pre-release" are found too
    req = urllib.request.Request(RELEASES_URL, headers=UA)
    with urllib.request.urlopen(req, timeout=timeout) as r:
        releases = json.loads(r.read().decode("utf-8"))
    want = f"_Windows_{arch()}.zip"
    best = None
    for rel in releases:
        if rel.get("draft"):
            continue
        tag = str(rel.get("tag_name", ""))
        if version_tuple(tag) <= version_tuple(current_version):
            continue
        for a in rel.get("assets", []):
            if str(a.get("name", "")).endswith(want):
                if best is None or version_tuple(tag) > version_tuple(best[0]):
                    best = (tag, a.get("browser_download_url"), str(rel.get("body", "") or ""))
    return best  # None when there is no newer release with a Windows build attached


def download_and_install(url: str, progress=None) -> str:
    """Downloads the zip, prepares an updater script and starts it. The caller must exit right after."""
    install_dir = os.path.dirname(os.path.abspath(sys.executable))
    work = tempfile.mkdtemp(prefix="satlink_update_")
    zip_path = os.path.join(work, "update.zip")

    req = urllib.request.Request(url, headers={"User-Agent": UA["User-Agent"]})
    with urllib.request.urlopen(req, timeout=60) as r, open(zip_path, "wb") as f:
        total = int(r.headers.get("Content-Length") or 0)
        done = 0
        while True:
            chunk = r.read(256 * 1024)
            if not chunk:
                break
            f.write(chunk)
            done += len(chunk)
            if progress and total:
                progress(done * 100 // total)

    extract = os.path.join(work, "files")
    with zipfile.ZipFile(zip_path) as z:
        z.extractall(extract)
    # the zip contains one top folder: use it if present
    entries = os.listdir(extract)
    src = os.path.join(extract, entries[0]) if len(entries) == 1 and os.path.isdir(os.path.join(extract, entries[0])) else extract
    if not os.path.exists(os.path.join(src, "SatLinkRemotePRO.exe")):
        raise RuntimeError("ملف التحديث ناقص")
    # keep the user's settings files
    for name in os.listdir(src):
        if name.lower().endswith(".json") and os.path.exists(os.path.join(install_dir, name)):
            os.remove(os.path.join(src, name))

    pid = os.getpid()
    bat = os.path.join(work, "apply_update.bat")
    with open(bat, "w", encoding="utf-8") as f:
        f.write(f"""@echo off
chcp 65001 >nul
:wait
tasklist /FI "PID eq {pid}" 2>nul | find "{pid}" >nul
if not errorlevel 1 (
  timeout /t 1 /nobreak >nul
  goto wait
)
taskkill /F /IM SatLinkRelayServer.exe >nul 2>&1
timeout /t 1 /nobreak >nul
xcopy "{src}\\*" "{install_dir}\\" /E /Y /Q /R >nul
start "" "{os.path.join(install_dir, 'SatLinkRemotePRO.exe')}"
""")
    subprocess.Popen(["cmd.exe", "/c", bat], creationflags=0x08000000, close_fds=True)
    return install_dir
