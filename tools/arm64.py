#!/usr/bin/env python3
"""arm64.py <objdump> <libmsgr.so of arm64>: looks for a known mistake of the compiler.

Rust 1.101 (LLVM 23.1) may read a `bool` field of an enum before it knows the variant and then clear it
with a mask of one bit: the other bits of a foreign byte stay, and Kotlin takes them for `true`.
Tests run on x86_64, where the code is right, so the release library is checked itself.
"""
import re
import subprocess
import sys

ONE_BIT = {"cset": "", "lsr": "#63", "ubfx": "#0x1", "and": "#0x1"}
READS = {"ldrb", "ldurb", "ldr", "ldur", "mov"}
NO_RESULT = re.compile(r"cmp|cmn|tst|st|cb|tb|b")

last, found, count = {}, [], 0
dump = subprocess.Popen([sys.argv[1], "-d", "--no-show-raw-insn", sys.argv[2]], stdout=subprocess.PIPE, text=True)
for line in dump.stdout:
    m = re.match(r"\s*([0-9a-f]+):\s+([\w.]+)\s*([^/<]*)", line)
    if not m:
        continue
    count += 1
    at, op, args = m[1], m[2], [a.strip() for a in m[3].split(",")]
    if op == "bic" and len(args) == 3:
        value, mask = (last.get(a[1:], ("", "")) for a in args[1:])
        if value[0] in READS and mask[0] in ONE_BIT and mask[1].endswith(ONE_BIT[mask[0]]):
            found.append(f"{at}: bic {', '.join(args)}")
    if re.fullmatch(r"[wx]\d+", args[0]) and (op == "bic" or not NO_RESULT.match(op)):
        last[args[0][1:]] = (op, args[-1])
print(f"{count} instructions, {len(found)} suspicious", *found, sep="\n")
sys.exit(bool(found) or dump.wait() != 0 or not count)
