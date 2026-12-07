"""Check package structure, native ABI and ELF load segment alignment."""
import struct
import sys
import zipfile

with zipfile.ZipFile(sys.argv[1]) as apk:
    assert apk.testzip() is None
    names = apk.namelist()
    assert "AndroidManifest.xml" in names and "classes.dex" in names
    libraries = [n for n in names if n.startswith("lib/") and n.endswith(".so")]
    assert libraries == ["lib/arm64-v8a/libayu_android.so"], libraries
    name = libraries[0]
    assert apk.getinfo(name).compress_type == zipfile.ZIP_STORED
    data = apk.read(name)
    assert data[:6] == b"\x7fELF\x02\x01"
    assert struct.unpack_from("<H", data, 18)[0] == 183
    phoff = struct.unpack_from("<Q", data, 32)[0]
    entsize, count = struct.unpack_from("<HH", data, 54)
    loads = 0
    for i in range(count):
        fields = struct.unpack_from("<IIQQQQQQ", data, phoff + entsize * i)
        if fields[0] == 1:  # PT_LOAD
            loads += 1
            assert fields[7] >= 16384, fields
            assert fields[2] % 16384 == fields[3] % 16384, fields
    assert loads
print("APK structure, ARM64 ELF and 16 KiB segment alignment: OK")
