#!/usr/bin/env python3
"""Build a BScan delta patch from one APK to another.

The format is the one Yank's Android applier documents and applies (bsdiff4's algorithm, with the three blocks
deflated with zlib instead of bzip2 because Android ships zlib), with BScan's own magic:

    "BSCAN1"          6 bytes
    newSize           8 bytes, little endian unsigned
    ctrlRawLen        4 bytes  } uncompressed lengths
    diffRawLen        4 bytes  }
    extraRawLen       4 bytes  }
    ctrlCompLen       4 bytes  } compressed lengths, in file order
    diffCompLen       4 bytes  }
    extraCompLen      4 bytes  }
    ctrl | diff | extra        zlib streams

The control block is (diffLen, extraLen, seek) triples in bsdiff's sign-magnitude 64-bit form.

This is a block matcher rather than bsdiff's suffix sort: the old file is cut into 4 KiB blocks and hashed, the new
file is walked in the same block size, and every block that exists in the old file becomes a diff (byte-wise
difference, which is all zeros when the block is identical) while everything else becomes extra bytes. It produces
a valid patch in exactly the format the applier reads, which is what matters; it does not claim to be optimal.

    python3 tools/mkdelta.py OLD.apk NEW.apk PATCH
"""
import hashlib
import struct
import sys
import zlib

MAGIC = b"BSCAN1"
BLOCK = 4096


def off_tout(value: int) -> bytes:
    """bsdiff's 64-bit sign-magnitude encoding."""
    negative = value < 0
    magnitude = -value if negative else value
    out = bytearray(8)
    for i in range(8):
        out[i] = magnitude & 0xFF
        magnitude >>= 8
    if negative:
        out[7] |= 0x80
    return bytes(out)


def main(old_path: str, new_path: str, patch_path: str) -> int:
    old = open(old_path, "rb").read()
    new = open(new_path, "rb").read()

    index = {}
    for i in range(0, len(old) - BLOCK + 1, BLOCK):
        digest = hashlib.sha1(old[i:i + BLOCK]).digest()
        index.setdefault(digest, i)

    ctrl = bytearray()
    diff = bytearray()
    extra = bytearray()
    # Where the applier will be in the old file. bsdiff's triple is "copy x, then y extra bytes, then seek z",
    # so a copy that starts somewhere else needs its own seek triple BEFORE it - getting that order wrong is what
    # made the first two patches reconstruct a different file, and the sha256 check is what caught it.
    applier_pos = 0
    pending_extra = bytearray()

    def flush_extra():
        nonlocal pending_extra
        if pending_extra:
            ctrl.extend(off_tout(0))
            ctrl.extend(off_tout(len(pending_extra)))
            ctrl.extend(off_tout(0))
            extra.extend(pending_extra)
            pending_extra = bytearray()

    for pos in range(0, len(new), BLOCK):
        block = new[pos:pos + BLOCK]
        target = index.get(hashlib.sha1(block).digest()) if len(block) == BLOCK else None
        if target is None:
            pending_extra.extend(block)
            continue
        flush_extra()
        if target != applier_pos:
            ctrl.extend(off_tout(0))
            ctrl.extend(off_tout(0))
            ctrl.extend(off_tout(target - applier_pos))
            applier_pos = target
        base = old[target:target + len(block)]
        ctrl.extend(off_tout(len(block)))
        ctrl.extend(off_tout(0))
        ctrl.extend(off_tout(0))
        diff.extend((a - b) & 0xFF for a, b in zip(block, base))
        applier_pos += len(block)
    flush_extra()

    ctrl_c = zlib.compress(bytes(ctrl), 9)
    diff_c = zlib.compress(bytes(diff), 9)
    extra_c = zlib.compress(bytes(extra), 9)

    header = MAGIC + struct.pack("<Q", len(new)) + struct.pack("<III", len(ctrl), len(diff), len(extra))
    header += struct.pack("<III", len(ctrl_c), len(diff_c), len(extra_c))
    with open(patch_path, "wb") as f:
        f.write(header)
        f.write(ctrl_c)
        f.write(diff_c)
        f.write(extra_c)

    print(f"old {len(old):,} B  new {len(new):,} B  patch {len(header) + len(ctrl_c) + len(diff_c) + len(extra_c):,} B"
          f"  ({(len(header) + len(ctrl_c) + len(diff_c) + len(extra_c)) * 100.0 / len(new):.1f}% of the new file)")
    return 0


if __name__ == "__main__":
    if len(sys.argv) != 4:
        print(__doc__)
        sys.exit(2)
    sys.exit(main(sys.argv[1], sys.argv[2], sys.argv[3]))
