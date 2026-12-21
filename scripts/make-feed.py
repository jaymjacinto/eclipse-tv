"""Generate a manifest from a signed Eclipse APK with Android SDK build tools on PATH."""
from pathlib import Path
import hashlib, json, re, subprocess, sys
if len(sys.argv) != 4 or sys.argv[2] not in ("stable", "beta"):
    raise SystemExit('Usage: python3 make-feed.py Eclipse-1130.apk stable "Release notes"')
apk, channel, notes = Path(sys.argv[1]), sys.argv[2], sys.argv[3]
signers = subprocess.check_output(["apksigner","verify","--print-certs",str(apk)],text=True)
if "Signer #1 certificate SHA-256 digest: 8c198569438d030ec870e372854bf0152a73970cf5c0af0de19d1bc8948e3446" not in signers:
    raise SystemExit("Different Eclipse signer")
line = subprocess.check_output(["aapt2","dump","badging",str(apk)],text=True).splitlines()[0]
fields = dict(re.findall(r"(\w+)='([^']*)'",line))
code, version = int(fields["versionCode"]),fields["versionName"]
if fields["name"] != "com.jaymjacinto.eclipse.tv" or apk.name != f"Eclipse-{code}.apk":
    raise SystemExit(f"Check package and filename. Expected Eclipse-{code}.apk")
if not re.fullmatch(r"\d+\.\d+\.\d+(-[a-zA-Z0-9-]+(\.[a-zA-Z0-9-]+)*)?",version) or (channel == "stable" and "-" in version):
    raise SystemExit("Invalid version for this channel")
size = apk.stat().st_size
if not 0 < size <= 536870912 or len(notes) > 4000:
    raise SystemExit("APK or release notes exceed limits")
h = hashlib.sha256()
with apk.open('rb') as f:
    for chunk in iter(lambda: f.read(1048576), b''):
        h.update(chunk)
data = dict(applicationId=fields["name"], version=version, versionCode=code, bytes=size, sha256=h.hexdigest(), notes=notes)
result = json.dumps(data, indent=2,ensure_ascii=False) + "\n"
if len(result.encode()) > 65536:
    raise SystemExit("Manifest too large")
Path("eclipse-"+channel+".json").write_text(result,encoding="utf8")
print(result)
