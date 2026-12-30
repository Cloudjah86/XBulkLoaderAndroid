#!/usr/bin/env python3
"""Minimaler Ersatz fuer Googles `zipalign`.

Relevante Regeln fuer ein installierbares APK:
  * Eintraege, die *unkomprimiert* (stored) gespeichert sind, muessen bei
    einem 4-Byte-gerade offset beginnen (wichtig z.B. fuer resources.arsc).
  * Optional (-p): .so-Dateien werden auf 4096 Bytes alignet.
  * Komprimierte Eintraege werden nicht alignet.

Das Alignment wird wie in AOSP ueblich ueber ein padding-im-extra-field
des lokalen Header erreicht; zentrales Verzeichnis und lokaler Header
bleiben konsistent, weil Python-zipfile `ZipInfo.extra` in beide schreibt.

Usage:
  zipalign.py [-p] <alignment> <in.apk> <out.apk>
  zipalign.py --check [-p] <alignment> <apk>
"""
import struct
import sys
import zipfile

LOCAL_SIG = b"PK\x03\x04"


def _data_offset(zf, info):
    """Offset, an dem die Daten dieses Eintrags beginnen (lokaler Header)."""
    fp = zf.fp
    fp.seek(info.header_offset)
    head = fp.read(30)
    if len(head) < 30 or head[:4] != LOCAL_SIG:
        raise ValueError(f"kein lokaler Header bei offset {info.header_offset}")
    (_, _, _, _, _, _, _, _, _, name_len, extra_len) = struct.unpack("<IHHHHHIIIHH", head)
    return info.header_offset + 30 + name_len + extra_len


def align_file(in_path, out_path, alignment=4, page_align_so=False):
    with zipfile.ZipFile(in_path) as zin:
        infos = zin.infolist()
        with zipfile.ZipFile(out_path, "w") as zout:
            for info in infos:
                data = zin.read(info.filename)
                stored = info.compress_type == zipfile.ZIP_STORED
                zi = zipfile.ZipInfo(info.filename, date_time=info.date_time)
                zi.compress_type = info.compress_type
                zi.external_attr = info.external_attr
                zi.internal_attr = info.internal_attr
                zi.create_system = info.create_system
                zi.comment = info.comment
                need = 0
                if stored:
                    need = alignment
                    if page_align_so and info.filename.endswith(".so"):
                        need = 4096
                if need:
                    offset = zout.fp.tell() if zout.fp is not None else 0
                    # Header-Groesse, die Python schreiben wird
                    name_len = len(zi.filename.encode("utf-8"))
                    extra_len = len(zi.extra)
                    pad = (need - ((offset + 30 + name_len + extra_len) % need)) % need
                    if pad:
                        zi.extra = b"\x00" * pad
                zout.writestr(zi, data)
    return out_path


def check_file(path, alignment=4, page_align_so=False):
    problems = []
    with zipfile.ZipFile(path) as zf:
        for info in zf.infolist():
            if info.compress_type != zipfile.ZIP_STORED:
                continue
            need = 4096 if (page_align_so and info.filename.endswith(".so")) else alignment
            off = _data_offset(zf, info)
            if off % need != 0:
                problems.append(f"{info.filename}: data offset {off} nicht {need}-Byte-alignet")
    return problems


def main(argv):
    args = list(argv)
    page = False
    check = False
    if "--check" in args:
        check = True
        args.remove("--check")
    if "-p" in args:
        page = True
        args.remove("-p")
    if len(args) == 2 and check:
        alignment = int(args[0])
        problems = check_file(args[1], alignment, page)
        if problems:
            print("NICHT alignet:")
            for p in problems:
                print("  " + p)
            return 1
        print(f"OK: {args[1]} ist {alignment}-Byte-alignet")
        return 0
    if len(args) == 3:
        alignment = int(args[0])
        align_file(args[1], args[2], alignment, page)
        problems = check_file(args[2], alignment, page)
        if problems:
            print("WARNUNG: Ausgabe nicht korrekt alignet:", file=sys.stderr)
            for p in problems:
                print("  " + p, file=sys.stderr)
            return 1
        print(f"OK: {args[2]} alignet ({alignment} Byte)")
        return 0
    print(__doc__)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
