#!/usr/bin/env python3
"""
Build, DEX (Google D8 9.6.1), Package (AOSP binary AXML + ARSC), ZipAlign,
v1/v2/v3 Sign & Verify SUDIP (np.com.sudip.erp) Android APK directly on Android ARM64!
"""

from __future__ import annotations

import glob
import math
import shutil
import struct
import subprocess
import zlib
from pathlib import Path

SUDIP_ROOT = Path(__file__).resolve().parent.parent
WORKSPACE = SUDIP_ROOT.parent
TOOLCHAIN = WORKSPACE / ".android_toolchain"
TC_KOTLIN = TOOLCHAIN / "kotlin"
BUILD_DIR = SUDIP_ROOT / ".apk_build"
DIST_DIR = SUDIP_ROOT / "dist"


def _png_chunk(ctype: bytes, payload: bytes) -> bytes:
    crc = zlib.crc32(ctype + payload) & 0xFFFFFFFF
    return struct.pack(">I", len(payload)) + ctype + payload + struct.pack(">I", crc)


def generate_sudip_icon_png(size: int = 192) -> bytes:
    """Render Deep Royal Blue (#0B57D0) & Emerald (#006C4C) SUDIP launcher icon."""
    rows = bytearray()
    cx = cy = (size - 1) / 2.0
    r_corner = size * 0.24
    pad = size * 0.04
    inner_half = size / 2.0 - pad

    for y in range(size):
        rows.append(0)
        dy = y - cy
        for x in range(size):
            dx = x - cx
            qx = abs(dx) - (inner_half - r_corner)
            qy = abs(dy) - (inner_half - r_corner)
            sd_box = math.hypot(max(qx, 0.0), max(qy, 0.0)) + min(max(qx, qy), 0.0) - r_corner
            if sd_box > 1.0:
                rows.extend((0, 0, 0, 0))
                continue

            r, g, b, a = 11, 87, 208, 255  # #0B57D0
            dist = math.hypot(dx, dy)
            if abs(dist - size * 0.30) < size * 0.045:
                r, g, b = 255, 255, 255
            elif dist <= size * 0.16:
                r, g, b = 0, 108, 76  # #006C4C emerald core
            if sd_box > 0.0:
                a = max(0, min(255, int(255 * (1.0 - sd_box))))
            rows.extend((r, g, b, a))

    ihdr = struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0)
    idat = zlib.compress(bytes(rows), 9)
    return b"\x89PNG\r\n\x1a\n" + _png_chunk(b"IHDR", ihdr) + _png_chunk(b"IDAT", idat) + _png_chunk(b"IEND", b"")


def build_string_pool_utf16(strings: list[str]) -> bytes:
    n = len(strings)
    offsets: list[int] = []
    blob = bytearray()
    for s in strings:
        offsets.append(len(blob))
        u16 = s.encode("utf-16le")
        char_len = len(u16) // 2
        if char_len > 0x7FFF:
            blob += struct.pack("<HH", 0x8000 | (char_len >> 16), char_len & 0xFFFF)
        else:
            blob += struct.pack("<H", char_len)
        blob += u16 + b"\x00\x00"
    while len(blob) % 4 != 0:
        blob.append(0)
    header_size = 28
    strings_start = header_size + 4 * n
    chunk_size = strings_start + len(blob)
    hdr = struct.pack("<HHIIIIII", 0x0001, 28, chunk_size, n, 0, 0, strings_start, 0)
    off_bytes = b"".join(struct.pack("<I", o) for o in offsets)
    return hdr + off_bytes + bytes(blob)


def build_resources_arsc(package_name: str) -> bytes:
    strings_list = [
        "SUDIP",
        "res/mipmap-xxxhdpi/ic_launcher.png",
        "res/xml/network_security_config.xml",
    ]
    global_pool = build_string_pool_utf16(strings_list)
    type_pool = build_string_pool_utf16(["string", "mipmap", "xml"])
    key_pool = build_string_pool_utf16(["app_name", "ic_launcher", "network_security_config"])

    def make_type_chunk(type_id: int, entry_count: int, specs: list[tuple[int, int, int]]) -> bytes:
        ts_hdr = struct.pack("<HHIIBBHI", 0x0202, 16, 16 + 4 * entry_count, type_id, 0, 0, entry_count)
        ts_flags = b"\x00" * (4 * entry_count)
        spec_chunk = ts_hdr + ts_flags

        entries_data = bytearray()
        entry_offsets = []
        for idx, str_idx, val_type in specs:
            entry_offsets.append(len(entries_data))
            entries_data += struct.pack("<HHII", 8, 0, idx, 0)
            entries_data += struct.pack("<HBB I", 8, 0, val_type, str_idx)
        config = struct.pack("<I", 56) + b"\x00" * 52
        entries_start = 84 + 4 * entry_count
        type_chunk_size = entries_start + len(entries_data)
        t_hdr = struct.pack("<HHIIBBHI", 0x0201, 84, type_chunk_size, type_id, 0, 0, entry_count)
        t_hdr2 = struct.pack("<I", entries_start) + config
        off_bytes = b"".join(struct.pack("<I", o) for o in entry_offsets)
        return spec_chunk + t_hdr + t_hdr2 + off_bytes + bytes(entries_data)

    # Fix struct pack format for ResTable_typeSpec (HHI BBHI -> 16 bytes: type(2)+hdrSize(2)+size(4)+id(1)+res0(1)+res1(2)+entryCount(4)=16)
    def make_type_block(type_id: int, key_idx: int, str_idx: int, val_type: int) -> bytes:
        spec = struct.pack("<HHIBBHI", 0x0202, 16, 20, type_id, 0, 0, 1) + struct.pack("<I", 0)
        entry = struct.pack("<HHI", 8, 0, key_idx) + struct.pack("<HBBI", 8, 0, val_type, str_idx)
        config = struct.pack("<I", 56) + b"\x00" * 52
        entries_start = 84 + 4
        t_chunk = struct.pack("<HHIBBHII", 0x0201, 84, entries_start + len(entry), type_id, 0, 0, 1, entries_start) + config + struct.pack("<I", 0) + entry
        return spec + t_chunk

    t1 = make_type_block(1, 0, 0, 0x03)
    t2 = make_type_block(2, 1, 1, 0x03)
    t3 = make_type_block(3, 2, 2, 0x03)

    pkg_name_u16 = package_name.encode("utf-16le")
    pkg_name_field = pkg_name_u16 + b"\x00" * (256 - len(pkg_name_u16))
    pkg_hdr_size = 288
    type_strings_offset = pkg_hdr_size
    key_strings_offset = type_strings_offset + len(type_pool)
    pkg_body = type_pool + key_pool + t1 + t2 + t3
    pkg_size = pkg_hdr_size + len(pkg_body)
    pkg_hdr = struct.pack("<HHII", 0x0200, pkg_hdr_size, pkg_size, 0x7F) + pkg_name_field + struct.pack("<IIIII", type_strings_offset, 0, key_strings_offset, 0, 0)
    pkg_chunk = pkg_hdr + pkg_body

    total_size = 12 + len(global_pool) + len(pkg_chunk)
    table_hdr = struct.pack("<HHII", 0x0002, 12, total_size, 1)
    return table_hdr + global_pool + pkg_chunk


def _axml_build(strings: list[str], res_ids: list[int], body_chunks: bytes) -> bytes:
    sp = build_string_pool_utf16(strings)
    rm = struct.pack("<HHI", 0x0180, 8, 8 + 4 * len(res_ids)) + b"".join(struct.pack("<I", i) for i in res_ids)
    total = 8 + len(sp) + len(rm) + len(body_chunks)
    return struct.pack("<HHI", 0x0003, 8, total) + sp + rm + body_chunks


def _axml_start_ns(prefix: int, uri: int) -> bytes:
    return struct.pack("<HHIIII", 0x0100, 24, 24, 1, 0xFFFFFFFF, prefix) + struct.pack("<I", uri)


def _axml_end_ns(prefix: int, uri: int) -> bytes:
    return struct.pack("<HHIIII", 0x0101, 24, 24, 1, 0xFFFFFFFF, prefix) + struct.pack("<I", uri)


def _axml_start_tag(ns: int, name: int, attrs: list[tuple[int, int, int, int, int]]) -> bytes:
    hdr = struct.pack("<HHIIII", 0x0102, 36, 36 + 20 * len(attrs), 1, 0xFFFFFFFF, ns)
    hdr += struct.pack("<IHHHH", name, 20, 20, len(attrs), 0) + struct.pack("<HHH", 0, 0, 0)
    ab = bytearray()
    for a_ns, a_name, raw, vtype, data in attrs:
        ab += struct.pack("<IIIHBBI", a_ns, a_name, raw, 8, 0, vtype, data)
    return hdr + bytes(ab)


def _axml_end_tag(ns: int, name: int) -> bytes:
    return struct.pack("<HHIIII", 0x0103, 24, 24, 1, 0xFFFFFFFF, ns) + struct.pack("<I", name)


def build_sudip_binary_manifest() -> bytes:
    # Resource IDs in alphabetical order of attribute names
    strings = [
        "android",                              # 0
        "http://schemas.android.com/apk/res/android",  # 1
        "allowBackup",                          # 2
        "exported",                             # 3
        "icon",                                 # 4
        "label",                                # 5
        "minSdkVersion",                        # 6
        "name",                                 # 7
        "networkSecurityConfig",                # 8
        "targetSdkVersion",                     # 9
        "theme",                                # 10
        "versionCode",                          # 11
        "versionName",                          # 12
        "windowSoftInputMode",                  # 13
        "manifest",                             # 14
        "package",                              # 15
        "uses-sdk",                             # 16
        "application",                          # 17
        "activity",                             # 18
        "intent-filter",                        # 19
        "action",                               # 20
        "category",                             # 21
        "np.com.sudip.erp",                     # 22
        "1.2.0",                                # 23
        "np.com.sudip.android.MainActivity",    # 24
        "android.intent.action.MAIN",           # 25
        "android.intent.category.LAUNCHER",     # 26
    ]
    res_ids = [
        0x01010280,  # allowBackup
        0x01010010,  # exported
        0x01010002,  # icon
        0x01010001,  # label
        0x0101020c,  # minSdkVersion
        0x01010003,  # name
        0x01010527,  # networkSecurityConfig
        0x01010270,  # targetSdkVersion
        0x01010000,  # theme
        0x0101021b,  # versionCode
        0x0101021c,  # versionName
        0x0101022b,  # windowSoftInputMode
    ]
    # Pad res_ids for indices 0..1 (android, uri) -> actually res_ids map 1:1 to string pool indices 0..N-1
    full_res_ids = [0, 0] + res_ids
    NS = 1
    NO_NS = 0xFFFFFFFF
    body = bytearray()
    body += _axml_start_ns(0, 1)
    body += _axml_start_tag(NO_NS, 14, [
        (NS, 11, 0xFFFFFFFF, 0x10, 4),          # versionCode=4
        (NS, 12, 23, 0x03, 23),                 # versionName="1.2.0"
        (NO_NS, 15, 22, 0x03, 22),              # package="np.com.sudip.erp"
    ])
    body += _axml_start_tag(NO_NS, 16, [
        (NS, 6, 0xFFFFFFFF, 0x10, 26),          # minSdkVersion=26
        (NS, 9, 0xFFFFFFFF, 0x10, 35),          # targetSdkVersion=35
    ])
    body += _axml_end_tag(NO_NS, 16)
    body += _axml_start_tag(NO_NS, 17, [
        (NS, 2, 0xFFFFFFFF, 0x12, 0),           # allowBackup=false
        (NS, 4, 0xFFFFFFFF, 0x01, 0x7F020000),  # icon=@mipmap/ic_launcher
        (NS, 5, 0xFFFFFFFF, 0x01, 0x7F010000),  # label=@string/app_name
        (NS, 8, 0xFFFFFFFF, 0x01, 0x7F030000),  # networkSecurityConfig=@xml/network_security_config
        (NS, 10, 0xFFFFFFFF, 0x01, 0x0103000A), # theme=@android:style/Theme.Material.Light.NoActionBar (0x0103022f -> use 0x0103000a NoTitleBar)
    ])
    body += _axml_start_tag(NO_NS, 18, [
        (NS, 3, 0xFFFFFFFF, 0x12, 0xFFFFFFFF),  # exported=true
        (NS, 7, 24, 0x03, 24),                  # name=MainActivity
        (NS, 13, 0xFFFFFFFF, 0x11, 0x10),       # adjustResize=0x10
    ])
    body += _axml_start_tag(NO_NS, 19, [])
    body += _axml_start_tag(NO_NS, 20, [(NS, 7, 25, 0x03, 25)])
    body += _axml_end_tag(NO_NS, 20)
    body += _axml_start_tag(NO_NS, 21, [(NS, 7, 26, 0x03, 26)])
    body += _axml_end_tag(NO_NS, 21)
    body += _axml_end_tag(NO_NS, 19)
    body += _axml_end_tag(NO_NS, 18)
    body += _axml_end_tag(NO_NS, 17)
    body += _axml_end_tag(NO_NS, 14)
    body += _axml_end_ns(0, 1)
    return _axml_build(strings, full_res_ids, bytes(body))


def build_network_security_config_axml() -> bytes:
    strings = ["network-security-config", "base-config", "cleartextTrafficPermitted"]
    res_ids = [0, 0, 0x01010526]
    NO_NS = 0xFFFFFFFF
    body = bytearray()
    body += _axml_start_tag(NO_NS, 0, [])
    body += _axml_start_tag(NO_NS, 1, [(NO_NS, 2, 0xFFFFFFFF, 0x12, 0)])
    body += _axml_end_tag(NO_NS, 1)
    body += _axml_end_tag(NO_NS, 0)
    return _axml_build(strings, res_ids, bytes(body))


def write_aligned_apk(out_path: Path, entries: list[tuple[str, bytes, bool]]) -> dict[str, int]:
    """Pack ZIP with 4-byte alignment for stored entries (resources.arsc, png)."""
    out_path.parent.mkdir(parents=True, exist_ok=True)
    buf = bytearray()
    central = bytearray()
    offsets: dict[str, int] = {}

    for name, data, store_uncompressed in entries:
        name_b = name.encode("utf-8")
        crc = zlib.crc32(data) & 0xFFFFFFFF
        if store_uncompressed:
            method = 0
            comp = data
            # 4-byte align data start
            header_len = 30 + len(name_b)
            pad = (4 - ((len(buf) + header_len) % 4)) % 4
            extra = b"\x00" * pad
        else:
            method = 8
            co = zlib.compressobj(9, zlib.DEFLATED, -zlib.MAX_WBITS)
            comp = co.compress(data) + co.flush()
            extra = b""

        local_off = len(buf)
        data_off = local_off + 30 + len(name_b) + len(extra)
        offsets[name] = data_off

        buf += struct.pack(
            "<IHHHHHIIIHH",
            0x04034B50, 20, 0, method, 0, 0, crc, len(comp), len(data), len(name_b), len(extra)
        ) + name_b + extra + comp

        central += struct.pack(
            "<IHHHHHHIIIHHHHHII",
            0x02014B50, 20, 20, 0, method, 0, 0, crc, len(comp), len(data),
            len(name_b), 0, 0, 0, 0, 0, local_off
        ) + name_b

    cd_off = len(buf)
    buf += central
    buf += struct.pack("<IHHHHIIH", 0x06054B50, 0, 0, len(entries), len(entries), len(central), cd_off, 0)
    out_path.write_bytes(bytes(buf))
    return offsets


def main() -> Path:
    if BUILD_DIR.exists():
        shutil.rmtree(BUILD_DIR)
    dex_dir = BUILD_DIR / "dex"
    signer_dir = BUILD_DIR / "signer"
    dex_dir.mkdir(parents=True, exist_ok=True)
    signer_dir.mkdir(parents=True, exist_ok=True)

    android_jar = TOOLCHAIN / "android-35.jar"
    r8_jar = TOOLCHAIN / "r8.jar"
    apksig_jar = TOOLCHAIN / "apksig.jar"

    gradle_cache = Path("/data/user/0/com.vscodroid/files/home/.gradle/caches/modules-2/files-2.1")
    datetime_jar = next(gradle_cache.glob("org.jetbrains.kotlinx/kotlinx-datetime-jvm/0.9.0/*/kotlinx-datetime-jvm-0.9.0.jar"))
    sqldelight_rt = next(gradle_cache.glob("app.cash.sqldelight/runtime-jvm/2.4.1/*/runtime-jvm-2.4.1.jar"))
    k25_compiler = next(gradle_cache.glob("org.jetbrains.kotlin/kotlin-compiler-embeddable/2.5.0/*/kotlin-compiler-embeddable-2.5.0.jar"))
    k25_stdlib = next(gradle_cache.glob("org.jetbrains.kotlin/kotlin-stdlib/2.5.0/*/kotlin-stdlib-2.5.0.jar"))
    k25_ser_core = next(gradle_cache.glob("org.jetbrains.kotlinx/kotlinx-serialization-core-jvm/1.13.0/*/kotlinx-serialization-core-jvm-1.13.0.jar"))
    k25_ser_json = next(gradle_cache.glob("org.jetbrains.kotlinx/kotlinx-serialization-json-jvm/1.13.0/*/kotlinx-serialization-json-jvm-1.13.0.jar"))
    k25_ser_plugin = next(gradle_cache.glob("org.jetbrains.kotlin/kotlin-serialization-compiler-plugin-embeddable/2.5.0/*/kotlin-serialization-compiler-plugin-embeddable-2.5.0.jar"))

    sudip_jars = [
        SUDIP_ROOT / "core/math-engine/build/libs/math-engine-jvm-1.0.0.jar",
        SUDIP_ROOT / "core/i18n-calendar/build/libs/i18n-calendar-jvm-1.0.0.jar",
        SUDIP_ROOT / "core/database/build/libs/database-jvm-1.0.0.jar",
        SUDIP_ROOT / "core/local-ai/build/libs/local-ai-jvm-1.0.0.jar",
        SUDIP_ROOT / "core/export-bi/build/libs/export-bi-jvm-1.0.0.jar",
        SUDIP_ROOT / "sudip-plugin-api/build/libs/sudip-plugin-api-jvm-1.0.0.jar",
        SUDIP_ROOT / "extensions/samples/build/libs/samples-jvm-1.0.0.jar",
        SUDIP_ROOT / "sector/accounting-erp/build/libs/accounting-erp-jvm-1.0.0.jar",
        SUDIP_ROOT / "sector/agritech/build/libs/agritech-jvm-1.0.0.jar",
        SUDIP_ROOT / "sector/healthcare/build/libs/healthcare-jvm-1.0.0.jar",
        SUDIP_ROOT / "sector/logistics/build/libs/logistics-jvm-1.0.0.jar",
        SUDIP_ROOT / "sector/energy-utility/build/libs/energy-utility-jvm-1.0.0.jar",
        SUDIP_ROOT / "sector/hospitality/build/libs/hospitality-jvm-1.0.0.jar",
        SUDIP_ROOT / "sector/education/build/libs/education-jvm-1.0.0.jar",
        SUDIP_ROOT / "sector/construction/build/libs/construction-jvm-1.0.0.jar",
        SUDIP_ROOT / "sector/cooperative/build/libs/cooperative-jvm-1.0.0.jar",
    ]

    compiler_cp = ":".join([
        str(k25_compiler),
        str(k25_stdlib),
        str(TC_KOTLIN / "kotlin-reflect.jar"),
        str(TC_KOTLIN / "kotlin-script-runtime.jar"),
        str(TC_KOTLIN / "kotlinx-coroutines-core.jar"),
        str(TC_KOTLIN / "annotations.jar"),
        str(TC_KOTLIN / "trove4j.jar"),
    ])
    runtime_cp = [
        str(android_jar),
        str(k25_stdlib),
        str(k25_ser_core),
        str(k25_ser_json),
        str(TC_KOTLIN / "kotlinx-coroutines-core.jar"),
        str(datetime_jar),
        str(sqldelight_rt),
        *[str(j) for j in sudip_jars],
    ]

    android_app_jar = BUILD_DIR / "sudip-android-app.jar"
    print("[1/6] Compiling MainActivity + SudipStore with Kotlin 2.5.0 K2...", flush=True)
    subprocess.run(
        [
            "java", "-Xmx1024m", "-cp", compiler_cp,
            "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
            "-no-stdlib", "-no-reflect", "-jvm-target", "17",
            "-Xskip-metadata-version-check",
            f"-Xplugin={k25_ser_plugin}",
            "-classpath", ":".join(runtime_cp),
            "-d", str(android_app_jar),
            str(SUDIP_ROOT / "core/ui/src/commonMain/kotlin/np/com/sudip/core/ui/SudipStore.kt"),
            str(SUDIP_ROOT / "app-android/src/main/kotlin/np/com/sudip/android/MainActivity.kt"),
        ],
        check=True,
    )

    dex_inputs = [
        str(android_app_jar),
        *[str(j) for j in sudip_jars],
        str(k25_stdlib),
        str(k25_ser_core),
        str(k25_ser_json),
        str(TC_KOTLIN / "kotlinx-coroutines-core.jar"),
        str(datetime_jar),
        str(sqldelight_rt),
    ]
    print(f"[2/6] Running Google D8 9.6.1 on {len(dex_inputs)} JARs...", flush=True)
    d8_cmd = [
        "java", "-Xmx1024m", "-cp", str(r8_jar),
        "com.android.tools.r8.D8",
        "--release", "--min-api", "26",
        "--lib", str(android_jar),
        "--output", str(dex_dir),
        *dex_inputs,
    ]
    subprocess.run(d8_cmd, check=True)
    dex_files = sorted(dex_dir.glob("classes*.dex"))
    assert dex_files, "D8 produced no classes.dex!"
    print(f"      Generated {[f.name for f in dex_files]}", flush=True)

    print("[3/6] Compiling resources & AndroidManifest.xml with official AAPT2 2.20...", flush=True)
    res_stage = BUILD_DIR / "res_stage"
    (res_stage / "mipmap-xxxhdpi").mkdir(parents=True, exist_ok=True)
    (res_stage / "values").mkdir(parents=True, exist_ok=True)
    (res_stage / "xml").mkdir(parents=True, exist_ok=True)
    (res_stage / "mipmap-xxxhdpi/ic_launcher.png").write_bytes(generate_sudip_icon_png(192))
    shutil.copy2(SUDIP_ROOT / "app-android/src/main/res/values/strings.xml", res_stage / "values/strings.xml")
    shutil.copy2(SUDIP_ROOT / "app-android/src/main/res/xml/network_security_config.xml", res_stage / "xml/network_security_config.xml")

    compiled_res_zip = BUILD_DIR / "compiled_res.zip"
    aapt2_base_apk = BUILD_DIR / "aapt2_base.apk"
    proot_py = WORKSPACE / ".venv/bin/python"
    proot_script = WORKSPACE / "tools/ida-workbench/proot_linux.py"
    aapt2_cmd = (
        f"/usr/bin/aapt2 compile --dir {res_stage} -o {compiled_res_zip} && "
        f"/usr/bin/aapt2 link -I {android_jar} --manifest {SUDIP_ROOT / 'app-android/src/main/AndroidManifest.xml'} "
        f"-A {SUDIP_ROOT / 'app-android/src/main/assets'} -o {aapt2_base_apk} {compiled_res_zip}"
    )
    subprocess.run([str(proot_py), str(proot_script), "exec", aapt2_cmd], check=True)

    import zipfile
    unsigned_apk = BUILD_DIR / "SUDIP-unsigned.apk"
    print("[4/6] Merging classes.dex + AAPT2 resources into 4-byte aligned unsigned APK...", flush=True)
    apk_entries: list[tuple[str, bytes, bool]] = []
    with zipfile.ZipFile(aapt2_base_apk, "r") as zf:
        for info in zf.infolist():
            data = zf.read(info.filename)
            store_uncompressed = info.filename == "resources.arsc" or info.filename.endswith(".png")
            apk_entries.append((info.filename, data, store_uncompressed))
    for df in dex_files:
        apk_entries.append((df.name, df.read_bytes(), False))
    write_aligned_apk(unsigned_apk, apk_entries)

    ks_path = SUDIP_ROOT / ".sudip-release.keystore"
    if not ks_path.exists():
        print("[5/6] Generating persistent PKCS12 keystore...", flush=True)
        subprocess.run(
            [
                "keytool", "-genkeypair", "-v",
                "-keystore", str(ks_path),
                "-storetype", "PKCS12",
                "-storepass", "sudiperp2026",
                "-alias", "sudip_erp",
                "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000",
                "-dname", "CN=SUDIP ERP, OU=Open Source, O=SUDIP, L=Kathmandu, ST=Bagmati, C=NP",
            ],
            check=True,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        )
    else:
        print("[5/6] Reusing persistent PKCS12 keystore...", flush=True)
    subprocess.run(
        ["javac", "-cp", str(apksig_jar), "-d", str(signer_dir), str(WORKSPACE / "tools/ApkSignAndVerify.java")],
        check=True,
    )

    DIST_DIR.mkdir(parents=True, exist_ok=True)
    signed_apk = DIST_DIR / "SUDIP-v1.2.0.apk"
    print("[6/6] Signing with Google apksig (Scheme v1 + v2 + v3)...", flush=True)
    res = subprocess.run(
        [
            "java", "-cp", f"{signer_dir}:{apksig_jar}",
            "ApkSignAndVerify",
            str(unsigned_apk), str(signed_apk), str(ks_path), "sudiperp2026", "sudip_erp",
        ],
        check=True,
        capture_output=True,
        text=True,
    )
    print("     ", res.stdout.strip(), flush=True)
    print(f"SUCCESS: {signed_apk} ({signed_apk.stat().st_size / 1024:.1f} KB)", flush=True)
    return signed_apk


if __name__ == "__main__":
    main()
