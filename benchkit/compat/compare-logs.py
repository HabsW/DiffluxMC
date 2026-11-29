#!/usr/bin/env python3
"""Compare plugin-compat server logs (stock vs confluence): enabled plugins, errors/exceptions, command output.
usage: compare-logs.py <stock server.log> <confluence server.log>"""
import re, sys
def load(p):
    lines = open(p, errors='replace').read().splitlines()
    norm = [re.sub(r'^\[\d\d:\d\d:\d\d ', '[', l) for l in lines]
    enabled = sorted(set(re.findall(r'\[(\S+)\] Enabling (\S+) v(\S+)', '\n'.join(norm))))
    errors = [l for l in norm if re.search(r'\b(ERROR|SEVERE)\]|Exception|Caused by|\tat ', l) and 'Confluence' not in l]
    warns = [l for l in norm if 'WARN]' in l]
    return lines, enabled, errors, warns
a, b = load(sys.argv[1]), load(sys.argv[2])
print(f"enabled plugins: stock={len(a[1])} confluence={len(b[1])}")
for x in sorted(set(a[1]) ^ set(b[1])):
    print('  ONLY IN', 'stock' if x in a[1] else 'confluence', x)
def key(l): return re.sub(r'\d+', '#', re.sub(r'~\[[^\]]*\]', '~[jar]', l))
ea, eb = set(map(key, a[2])), set(map(key, b[2]))
print(f"error/exception lines: stock={len(a[2])} confluence={len(b[2])}; new in confluence: {len(eb - ea)}")
for l in sorted(eb - ea)[:40]:
    print('  NEW:', l[:200])
wa, wb = set(map(key, a[3])), set(map(key, b[3]))
print(f"warnings: stock={len(a[3])} confluence={len(b[3])}; new in confluence: {len(wb - wa)}")
for l in sorted(wb - wa)[:25]:
    print('  NEWWARN:', l[:200])
