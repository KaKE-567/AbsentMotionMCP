import hashlib
import json
from pathlib import Path
import subprocess
import zipfile

folder = Path(__file__).resolve().parent
paths = subprocess.check_output(["git","ls-files","--","absentmotion-mcp"],cwd=folder,text=True).splitlines()
if "absentmotion-mcp/SKILL.md" not in paths:
    raise SystemExit("Stage the package files first")
manifest = {}
for path in paths:
    if path.endswith((".md",".py",".json")):
        manifest[path.split("/",1)[1]] = hashlib.sha256((folder/path).read_bytes()).hexdigest()
(folder/"manifest.json").write_text(json.dumps(manifest,indent=2)+"\n",encoding="utf8")
dest = folder.parent/"output"/"AbsentMotion-MCP-Skill-v8.0-preview.1.zip"
dest.parent.mkdir(exist_ok=True)
with zipfile.ZipFile(dest, "w", compression=zipfile.ZIP_DEFLATED) as z:
    z.write(folder/"install.py", "__main__.py")
    z.write(folder/"manifest.json","manifest.json")
    for path in manifest:
        rel = "absentmotion-mcp/"+path
        z.write(folder/rel,rel)
print(dest)
