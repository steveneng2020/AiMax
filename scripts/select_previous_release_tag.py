#!/usr/bin/env python3
"""Select the highest strict SemVer tag below the requested release tag."""
import re
import sys

def parse(value):
    match=re.fullmatch(r"v(\d+)\.(\d+)\.(\d+)(?:-([0-9A-Za-z.-]+))?",value)
    if not match: return None
    major,minor,patch,pre=match.groups()
    return (int(major),int(minor),int(patch),1 if pre is None else 0,pre or "")

want=sys.argv[1] if len(sys.argv)>1 else ""
want_key=parse(want)
if want_key is None:
    print(f"invalid release tag: {want}",file=sys.stderr)
    raise SystemExit(2)
valid=[]
for line in sys.stdin:
    tag=line.strip()
    key=parse(tag)
    if key is not None and key < want_key:
        valid.append((key,tag))
print(max(valid)[1] if valid else "")
