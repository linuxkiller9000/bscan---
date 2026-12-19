#!/usr/bin/env python3
"""Apply a BScan delta patch, mirroring the Android applier exactly.

Used to prove a patch reconstructs the published APK byte for byte before it is published, which is the same check
Yank's release script does. If this and the Kotlin applier ever disagree, the Kotlin one is the one that matters and
this is the one that is wrong.

    python3 tools/applydelta.py OLD.apk PATCH NEW.apk
"""
import struct
import sys
import zlib

MAGIC = b"BSCAN1"
HEADER = 38
MAX_NEW_SIZE = 512 * 1024 * 1024


class PatchError(Exception):
    pass


def off_tin(b, at):
    y = b[at + 7] & 0x7F
    for i in range(6, -1, -1):
        y = (y << 8) + b[at + i]
    return -y if b[at + 7] & 0x80 else y


def apply(old_path, patch_path, out_path):
    old = open(old_path, "rb").read()
    raw = open(patch_path, "rb").read()
    if len(raw) < HEADER or raw[:6] != MAGIC:
        raise PatchError("not a BScan delta patch")
    new_size = struct.unpack("<Q", raw[6:14])[0]
    if new_size <= 0 or new_size > MAX_NEW_SIZE:
        raise PatchError("impossible size")
    ctrl_raw, diff_raw, extra_raw = struct.unpack("<III", raw[14:26])
    ctrl_c, diff_c, extra_c = struct.unpack("<III", raw[26:38])
    if ctrl_raw % 24:
        raise PatchError("malformed control block")
    if HEADER + ctrl_c + diff_c + extra_c != len(raw):
        raise PatchError("patch size does not match its header")
    if diff_raw + extra_raw != new_size:
        raise PatchError("sizes do not add up")
    off = HEADER
    ctrl = zlib.decompress(raw[off:off + ctrl_c]); off += ctrl_c
    diff = zlib.decompress(raw[off:off + diff_c]); off += diff_c
    extra = zlib.decompress(raw[off:off + extra_c])
    if len(ctrl) != ctrl_raw:
        raise PatchError("control block did not decompress")

    out = bytearray()
    old_pos = 0
    ctrl_pos = 0
    diff_pos = 0
    extra_pos = 0
    while len(out) < new_size:
        if ctrl_pos + 24 > len(ctrl):
            raise PatchError("control block ended early")
        x = off_tin(ctrl, ctrl_pos)
        y = off_tin(ctrl, ctrl_pos + 8)
        z = off_tin(ctrl, ctrl_pos + 16)
        ctrl_pos += 24
        if x < 0 or y < 0:
            raise PatchError("negative length")
        if len(out) + x + y > new_size:
            raise PatchError("writes past the end")
        for i in range(x):
            base = old[old_pos + i] if 0 <= old_pos + i < len(old) else 0
            out.append((diff[diff_pos + i] + base) & 0xFF)
        diff_pos += x
        old_pos += x
        out.extend(extra[extra_pos:extra_pos + y])
        extra_pos += y
        old_pos += z
    if len(out) != new_size:
        raise PatchError("wrong output size")
    open(out_path, "wb").write(bytes(out))


if __name__ == "__main__":
    if len(sys.argv) != 4:
        print(__doc__)
        sys.exit(2)
    apply(sys.argv[1], sys.argv[2], sys.argv[3])
    print("ok")
