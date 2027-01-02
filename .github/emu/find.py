"""Prints the centre "x y" of the first UI node in a uiautomator dump that matches: id <exact>, text <regex>, desc <regex>."""
import re
import sys
import xml.etree.ElementTree as ET

path, kind, value = sys.argv[1:4]
last = len(sys.argv) > 4 and sys.argv[4] == "last"
found = None
try:
    root = ET.parse(path).getroot()
except (ET.ParseError, OSError):
    sys.exit(1)
attr = {"id": "resource-id", "text": "text", "desc": "content-desc"}[kind]
pattern = re.compile(value, re.IGNORECASE)
for node in root.iter("node"):
    got = node.get(attr, "")
    hit = (got == value or got.endswith(":id/" + value)) if kind == "id" else bool(got) and pattern.search(got)
    if hit:
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds", "")))
        if x2 > x1 and y2 > y1:
            found = ((x1 + x2) // 2, (y1 + y2) // 2)
            if not last:
                break
if found is None:
    sys.exit(1)
print(*found)
