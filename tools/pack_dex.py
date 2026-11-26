# -*- coding: utf-8 -*-
"""把 build/dex/classes.dex 和 META-INF/xposed/* 打进 aapt 生成的 APK。

libxposed 新 API 的模块元数据不在 assets 里，而在 APK 根部的
META-INF/xposed/{java_init.list,scope.list,module.prop}。
"""
import os
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
apk = os.path.join(ROOT, "build", "base.apk")
dex = os.path.join(ROOT, "build", "dex", "classes.dex")
metainf = os.path.join(ROOT, "meta-inf", "META-INF", "xposed")
out = os.path.join(ROOT, "build", "unsigned.apk")

if not os.path.isfile(apk):
    sys.exit("missing " + apk)
if not os.path.isfile(dex):
    sys.exit("missing " + dex)
if not os.path.isdir(metainf):
    sys.exit("missing " + metainf)

extra = {}
for name in ("java_init.list", "scope.list", "module.prop"):
    p = os.path.join(metainf, name)
    if not os.path.isfile(p):
        sys.exit("missing " + p)
    extra["META-INF/xposed/" + name] = open(p, "rb").read()

if os.path.exists(out):
    os.remove(out)

with zipfile.ZipFile(apk, "r") as zin, zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as zout:
    for item in zin.infolist():
        if item.filename.lower() == "classes.dex":
            continue
        # 老格式的 assets/xposed_init 留着也没用，新 API 不读它
        zout.writestr(item, zin.read(item.filename))
    zout.write(dex, "classes.dex")
    for name, data in extra.items():
        zout.writestr(name, data)

print("packed:", out, os.path.getsize(out), "bytes")
with zipfile.ZipFile(out) as z:
    for n in sorted(z.namelist()):
        print("  ", n, z.getinfo(n).file_size)
