#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
postbuild_fix.py -- era-e10-forge 发布前修正（幂等，可重复执行）

用法：在 era-e10-forge 目录下，任何 compileJava / jar 之后执行
    python postbuild_fix.py

为什么需要：
  1) Forge 26.1 传递的 Mixin 0.8.7，其 CompatibilityLevel 枚举止于
     JAVA_21 (major 65)；而 build.gradle 的 options.release = 25 会把
     SyncPauseMixin / TempCleanupMixin 编成 major 69，Mixin 拒绝 transform。
     不能全局降 release 到 21：forge artifact 声明 JVM 25+，Gradle 的
     variant 匹配会直接拒绝依赖解析（已实测）。
     不能写 compatibilityLevel=JAVA_25：枚举里没有该值（已实测）。
     mccore 58 个源文件零命中 Java 22-25 特性，故改 class 版本章与
     --release 21 重编在语义上等价。
  2) targets=26.1,26.1.1,26.1.2,26.2,26.3 五档共用一份 mods.toml，
     loaderVersion 是下界：[65,) 会排除前三档，必须用 [62,)。

无改动时完全不碰 jar；有改动时先备份 <jar>.bak_pre_postbuild 再重打包。
"""
import os, sys, zipfile, shutil

HERE = os.path.dirname(os.path.abspath(__file__))
JAR  = os.path.join(HERE, 'build', 'libs', 'yunyy-mv-e10-forge-1.0.0.jar')
CLS  = os.path.join(HERE, 'build', 'classes', 'java', 'main')
TOML = os.path.join(HERE, 'src', 'era', 'resources', 'META-INF', 'mods.toml')

TARGETS = [
    'com/eecccm/yunyy/mccore/mixin/client/SyncPauseMixin.class',
    'com/eecccm/yunyy/mccore/mixin/client/TempCleanupMixin.class',
]
WANT_MAJOR = 65
OLD_LOADER = 'loaderVersion="[65,)"'
WANT_LOADER = 'loaderVersion="[62,)"'

def major(d):
    return (d[6] << 8) | d[7]

def to65(d):
    return d[:6] + bytes([0, WANT_MAJOR]) + d[8:] if major(d) == 69 else d

changed = False
log = []

# 1) 编译产物源头
for t in TARGETS:
    p = os.path.join(CLS, t.replace('/', os.sep))
    if not os.path.isfile(p):
        log.append('CLASSES MISSING ' + t)
        continue
    d = open(p, 'rb').read()
    nd = to65(d)
    if nd != d:
        open(p, 'wb').write(nd)
        changed = True
        log.append('CLASSES PATCH %s 69 -> %d' % (t, WANT_MAJOR))
    else:
        log.append('CLASSES OK %s major=%d' % (t, major(d)))

# 2) 源 TOML
if os.path.isfile(TOML):
    t = open(TOML, 'rb').read().decode('utf-8')
    if OLD_LOADER in t:
        open(TOML, 'wb').write(t.replace(OLD_LOADER, WANT_LOADER).encode('utf-8'))
        changed = True
        log.append('TOML SRC -> [62,)')
    else:
        cur = [l.strip() for l in t.splitlines() if 'loaderVersion' in l]
        log.append('TOML SRC OK ' + (cur[0] if cur else '(none)'))
else:
    log.append('TOML SRC MISSING')

# 3) jar（仅在需要时重打包）
if not os.path.isfile(JAR):
    print('\n'.join(log)); print('JAR MISSING'); sys.exit(1)

zin = zipfile.ZipFile(JAR, 'r')
items, jar_changed = [], False
for info in zin.infolist():
    data = zin.read(info.filename)
    if info.filename in TARGETS:
        nd = to65(data)
        if nd != data:
            data = nd; jar_changed = True
            log.append('JAR PATCH %s -> %d' % (info.filename, WANT_MAJOR))
    if info.filename == 'META-INF/mods.toml':
        s = data.decode('utf-8')
        if OLD_LOADER in s:
            data = s.replace(OLD_LOADER, WANT_LOADER).encode('utf-8')
            jar_changed = True
            log.append('JAR TOML -> [62,)')
    items.append((info, data))
zin.close()

if jar_changed:
    bak = JAR + '.bak_pre_postbuild'
    shutil.copy2(JAR, bak)
    zout = zipfile.ZipFile(JAR, 'w')
    for info, data in items:
        zi = zipfile.ZipInfo(info.filename, date_time=info.date_time)
        zi.compress_type = info.compress_type
        zi.external_attr = info.external_attr
        zi.internal_attr = info.internal_attr
        zi.create_system = info.create_system
        zi.comment = info.comment
        zi.extra = info.extra
        zout.writestr(zi, data)
    zout.close()
    changed = True
    log.append('JAR REBUILT backup=' + os.path.basename(bak))
else:
    log.append('JAR UNCHANGED (already fixed)')

# 4) 验收（无论是否改动都执行）
z = zipfile.ZipFile(JAR, 'r')
infos = z.infolist()
names = set(i.filename for i in infos)
for t in TARGETS:
    log.append('VERIFY %s major=%d' % (t, major(z.read(t))))
for l in z.read('META-INF/mods.toml').decode('utf-8').splitlines():
    if 'loaderVersion' in l or 'modId' in l or l.startswith('version='):
        log.append('TOML ' + l.strip())
dist = {}
for i in infos:
    if i.filename.endswith('.class'):
        m = major(z.read(i.filename))
        dist[m] = dist.get(m, 0) + 1
log.append('ENTRIES %d' % len(infos))
log.append('MAJORDIST ' + ' '.join('%d:%d' % kv for kv in sorted(dist.items())))
log.append('ENTRY @Mod = %s' % ('com/eecccm/yunyy/forge/YunyyForgeMod.class' in names))
log.append('HAS mixins.json = %s' % ('yunyy.mixins.json' in names))
log.append('POLLUTION jars=%d fabric=%d maven=%d' % (
    sum(1 for n in names if n.startswith('META-INF/jars/')),
    sum(1 for n in names if 'fabric.mod.json' in n),
    sum(1 for n in names if n.startswith('META-INF/maven/'))))
z.close()
print('\n'.join(log))
print('RESULT ' + ('CHANGED' if changed else 'NOCHANGE'))