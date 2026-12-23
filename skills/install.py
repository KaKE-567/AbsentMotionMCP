import argparse
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
from pathlib import Path
import re
import shutil
import sys
import tempfile
from urllib.request import urlopen
import zipfile

BASE = "https://raw.githubusercontent.com/KaKE-567/AbsentMotionMCP/mcp-server/skills/"
NAME = "absentmotion-mcp"
LESSONS = "memory/editing-lessons.md"


def download(path):
    with urlopen(BASE + path, timeout=40) as response:
        return response.read(512001)


def validate(data):
    manifest = json.loads(data)
    if not isinstance(manifest, dict) or not 1 <= len(manifest) <= 100:
        raise ValueError("Invalid package manifest")
    for path in manifest:
        if not re.fullmatch(r"(?:[a-zA-Z0-9_-]+/)*[a-zA-Z0-9_-]+\.(?:md|json|py)", path):
            raise ValueError("Invalid package filename")
    return manifest


def read_package():
    source = Path(__file__).resolve().parent
    if zipfile.is_zipfile(sys.argv[0]):
        with zipfile.ZipFile(sys.argv[0]) as z:
            manifest = validate(z.read("manifest.json"))
            files = {p: z.read(NAME+"/"+p) for p in manifest}
    elif (source/"manifest.json").is_file() and (source/NAME).is_dir():
        manifest = validate((source/"manifest.json").read_bytes())
        files = {p:(source/NAME/p).read_bytes() for p in manifest}
    else:
        manifest = validate(download("manifest.json"))
        with ThreadPoolExecutor(max_workers=4) as pool:
            files = dict(zip(manifest, pool.map(download, [NAME+"/"+p for p in manifest])))
    for path, data in files.items():
        if hashlib.sha256(data).hexdigest() != manifest[path]:
            raise ValueError("Version mismatch for "+path+". Retry after the update finishes.")
    if not {"SKILL.md",LESSONS,"scripts/selftest.py"} <= files.keys():
        raise ValueError("Incomplete package")
    return files


def install(files, home, claude):
    folder = home / (".claude" if claude else ".agents")
    root = folder / "skills"
    dest = root / NAME
    if dest.is_symlink() or (dest.exists() and not (dest/"SKILL.md").is_file()):
        raise ValueError("Unexpected installation directory, left unchanged")
    root.mkdir(parents=True, exist_ok=True)
    stage = Path(tempfile.mkdtemp(prefix=".am-stage-", dir=folder))
    backup = None
    try:
        for path, data in files.items():
            target = stage/path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(data)
        for note in (LESSONS, "memory/claude-local.md"):
            prior = dest/note
            if prior.is_file() and not prior.is_symlink() and not prior.parent.is_symlink():
                shutil.copyfile(prior, stage/note)
        if dest.exists():
            archive = Path(tempfile.mkdtemp(prefix="am-backup-", dir=folder))
            backup = archive/NAME
            dest.rename(backup)
        try:
            stage.rename(dest)
        except OSError:
            if backup:
                backup.rename(dest)
            raise
    finally:
        if stage.exists():
            shutil.rmtree(stage)
    print("Installed", dest)
    if backup:
        print("Previous copy saved at", backup)
    print("Run python3", dest/"scripts/selftest.py")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Install AbsentMotion for Codex and Gemini CLI, or Claude Code.")
    parser.add_argument("--claude", action="store_true")
    args = parser.parse_args()
    try:
        install(read_package(), Path.home(), args.claude)
    except (ValueError, KeyError, OSError, zipfile.BadZipFile) as exc:
        sys.exit(str(exc))
