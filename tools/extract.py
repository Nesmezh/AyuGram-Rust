"""Extract only reference assets; pin the full APK and record each resource digest."""
import hashlib
import json
from pathlib import Path
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[1]
APK_SHA256 = "b7195bd9f3126543566acf3e1e5d3d1cc1fa163db927e85918877f7cb65cb113"

def selected(path):
    parts = path.split("/")
    return (
        len(parts) == 2 and parts[0] == "assets" and parts[1].endswith(".attheme")
        or len(parts) == 3 and parts[:2] == ["assets", "fonts"]
        or len(parts) == 4 and parts[0] == "assets"
        and (parts[1], parts[3]) in {("ayu_locales", "ayu.xml"), ("extera_locales", "extera.xml")}
        and parts[2].startswith("values")
    ) and all(p not in ("", ".", "..") and "\\" not in p for p in parts)

def main():
    apk = Path(sys.argv[1])
    out = ROOT / "original-assets"
    with apk.open("rb") as file:
        if hashlib.file_digest(file, "sha256").hexdigest() != APK_SHA256:
            raise ValueError("Reference APK SHA-256 mismatch")
        with zipfile.ZipFile(file) as archive:
            names = sorted(n for n in archive.namelist() if selected(n))
            if len(names) != 81 or len(set(names)) != 81:
                raise ValueError("Unexpected resource inventory")
            entries = []
            for name in names:
                data = archive.read(name)
                dest = out / name
                dest.parent.mkdir(parents=True, exist_ok=True)
                dest.write_bytes(data)
                entries.append({"path": name, "bytes": len(data), "sha256": hashlib.sha256(data).hexdigest()})
            (out / "resource-manifest.json").write_text(json.dumps({"apk_sha256": APK_SHA256, "entries": entries}, indent=2) + "\n")
    print(f"Extracted and hashed {len(entries)} pinned resources")

if __name__ == "__main__":
    main()
