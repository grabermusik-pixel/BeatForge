#!/usr/bin/env python3
"""Baut aus dem gemeinsamen Programm (Uber-JAR) zwei Mac-Programme als DMG – ohne Apple-Rechner.

Gebraucht werden: java (jlink, jmod), rcodesign, dmg und hfsplus (libdmg-hfsplus), mkfs.hfsplus.
Aufbau wie bei Apples üblichem Java-Paketierer: nativer Starter, eigene Java-Laufzeit, Signatur ohne Zertifikat.
"""
import os, plistlib, shutil, subprocess, sys, urllib.request, tarfile

VERSION = "2.0.0"
JAR, OUT = os.path.abspath(sys.argv[1]), os.path.abspath(sys.argv[2])
WORK = os.path.abspath(sys.argv[3] if len(sys.argv) > 3 else "/tmp/bf-mac")
HERE = os.path.dirname(os.path.abspath(__file__))
JDK = "jdk-17.0.13+11"
MODULES = "java.base,java.desktop,java.logging,java.management,java.naming,java.prefs,java.instrument,java.xml,java.datatransfer,java.net.http,jdk.unsupported,jdk.crypto.ec"
TOOL = lambda n: os.environ.get(n.upper().replace("-", "_").replace(".", "_"), n)

def run(*a, **k):
    print("$", " ".join(str(x) for x in a)[:160]); subprocess.run(a, check=True, **k)

def build(arch, label):
    w = os.path.join(WORK, label); shutil.rmtree(w, ignore_errors=True); os.makedirs(w)
    tgz = os.path.join(WORK, f"jdk-{arch}.tgz")
    if not os.path.exists(tgz):
        v = JDK.replace("jdk-", "").replace("+", "_")
        url = f"https://github.com/adoptium/temurin17-binaries/releases/download/{JDK.replace('+', '%2B')}/OpenJDK17U-jdk_{arch}_mac_hotspot_{v}.tar.gz"
        print("lade", url); urllib.request.urlretrieve(url, tgz)
    with tarfile.open(tgz) as t: t.extractall(w, filter="tar")
    home = os.path.join(w, JDK, "Contents", "Home")
    app = os.path.join(w, "root", "BeatForge.app"); c = os.path.join(app, "Contents")
    for d in ("MacOS", "Resources", "app", "runtime/Contents/MacOS"): os.makedirs(os.path.join(c, d))
    # Java-Laufzeit nur mit den benötigten Teilen; die Mac-Bibliotheken bleiben unangetastet (Signatur)
    run("jlink", "--module-path", os.path.join(home, "jmods"), "--add-modules", MODULES, "--strip-java-debug-attributes", "--no-man-pages", "--no-header-files", "--compress=2", "--output", os.path.join(c, "runtime/Contents/Home"))
    shutil.copy2(os.path.join(c, "runtime/Contents/Home/lib/libjli.dylib"), os.path.join(c, "runtime/Contents/MacOS/libjli.dylib"))
    base = {"CFBundleDevelopmentRegion": "de", "CFBundleInfoDictionaryVersion": "6.0", "CFBundleShortVersionString": VERSION, "CFBundleVersion": VERSION}
    with open(os.path.join(c, "runtime/Contents/Info.plist"), "wb") as f: plistlib.dump({**base, "CFBundleExecutable": "libjli.dylib", "CFBundleIdentifier": "de.grabermusik.beatforge.runtime", "CFBundleName": "Java", "CFBundlePackageType": "BNDL", "CFBundleSignature": "????"}, f)
    # nativer Starter aus dem Java-Paketierer
    m = os.path.join(w, "jp"); run("jmod", "extract", "--dir", m, os.path.join(home, "jmods", "jdk.jpackage.jmod"))
    exe = os.path.join(c, "MacOS/BeatForge"); shutil.copy2(os.path.join(m, "classes/jdk/jpackage/internal/resources/jpackageapplauncher"), exe); os.chmod(exe, 0o755)
    shutil.copy2(JAR, os.path.join(c, "app/BeatForge.jar"))
    with open(os.path.join(c, "app/BeatForge.cfg"), "w") as f:
        f.write("[Application]\napp.classpath=$APPDIR/BeatForge.jar\napp.mainclass=app.beatforge.desktop.MainKt\n\n[JavaOptions]\n"
                f"java-options=-Djpackage.app-version={VERSION}\njava-options=-Xmx1500m\njava-options=-Dapple.awt.application.appearance=NSAppearanceNameDarkAqua\njava-options=-Dfile.encoding=UTF-8\n")
    shutil.copy2(os.path.join(HERE, "icon/BeatForge.icns"), os.path.join(c, "Resources/BeatForge.icns"))
    with open(os.path.join(c, "PkgInfo"), "w") as f: f.write("APPL????")
    with open(os.path.join(c, "Info.plist"), "wb") as f:
        plistlib.dump({**base, "CFBundleExecutable": "BeatForge", "CFBundleIconFile": "BeatForge.icns", "CFBundleIdentifier": "de.grabermusik.beatforge", "CFBundleName": "BeatForge", "CFBundleDisplayName": "BeatForge",
                       "CFBundlePackageType": "APPL", "CFBundleSignature": "????", "LSMinimumSystemVersion": "11.0", "LSApplicationCategoryType": "public.app-category.music", "NSHighResolutionCapable": True,
                       "NSSupportsAutomaticGraphicsSwitching": True, "NSMicrophoneUsageDescription": "BeatForge nimmt Gesang über das Mikrofon auf."}, f)
    run(TOOL("rcodesign"), "sign", "--entitlements-xml-file", os.path.join(HERE, "rechte.plist"), app, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    # DMG: Mac-Dateisystem füllen und in Apples Abbild-Format umwandeln
    raw = os.path.join(w, "raw.hfs"); size = sum(os.path.getsize(os.path.join(d, x)) for d, _, fs in os.walk(app) for x in fs if not os.path.islink(os.path.join(d, x)))
    with open(raw, "wb") as f: f.truncate((size // (1 << 20) + 30) << 20)
    run(TOOL("mkfs.hfsplus"), "-v", "BeatForge", raw, stdout=subprocess.DEVNULL)
    hfs = TOOL("hfsplus")
    run(hfs, raw, "addall", os.path.join(w, "root"), "/", stdout=subprocess.DEVNULL)
    run(hfs, raw, "symlink", "/Programme", "/Applications", stdout=subprocess.DEVNULL)
    for d, _, fs in os.walk(app):
        for x in fs:
            p = os.path.join(d, x)
            if os.access(p, os.X_OK) and not os.path.islink(p): subprocess.run([hfs, raw, "chmod", "755", "/" + os.path.relpath(p, os.path.join(w, "root"))], check=True, stdout=subprocess.DEVNULL)
    dmg = os.path.join(OUT, f"BeatForge-{VERSION}-{label}.dmg")
    if os.path.exists(dmg): os.remove(dmg)
    run(TOOL("dmg"), "build", raw, dmg, stdout=subprocess.DEVNULL)
    print(dmg, os.path.getsize(dmg) >> 20, "MB")

os.makedirs(OUT, exist_ok=True); os.makedirs(WORK, exist_ok=True)
build("aarch64", "Apple-Silicon"); build("x64", "Intel")
