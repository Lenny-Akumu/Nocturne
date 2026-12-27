#!/usr/bin/env python3
"""Fails when a jar in the app image needs a newer Java than the bundled runtime. Usage: check_java.py <app image dir>"""
import pathlib, re, struct, sys, zipfile

root = pathlib.Path(sys.argv[1])
release = next((p for p in root.rglob("release") if "JAVA_VERSION=" in p.read_text(errors="ignore")), None)
if not release:
    sys.exit("no Java runtime in " + str(root))
java = int(re.search(r'JAVA_VERSION="(\d+)', release.read_text()).group(1))
jars = list(root.rglob("*.jar"))
if not jars:
    sys.exit("no jars in " + str(root))
bad = []
for jar in jars:
    with zipfile.ZipFile(jar) as z:
        need = max((struct.unpack(">H", z.read(n)[6:8])[0] - 44 for n in z.namelist()
                    if n.endswith(".class") and not n.startswith("META-INF/versions/")), default=0)
    if need > java:
        bad.append(f"{jar.name} needs Java {need}")
print(f"{len(jars)} jars checked against Java {java}")
if bad:
    sys.exit("\n".join(bad))
