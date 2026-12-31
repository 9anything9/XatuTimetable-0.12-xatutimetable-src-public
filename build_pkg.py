import os, sys, shutil, subprocess, zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = HERE if os.path.isdir(os.path.join(HERE, "outputs", "XatuTimetable")) else os.path.dirname(HERE)

# usage: python build_pkg.py <github_name> <out_apk>
GH = sys.argv[1] if len(sys.argv) > 1 else "xatutimetable"
OUT = sys.argv[2] if len(sys.argv) > 2 else os.path.join(ROOT, "outputs", "XatuTimetable-0.12-xatutimetable.apk")
PKG = "com.github." + GH + ".timetableview"
APP  = os.path.join(ROOT, "outputs", "XatuTimetable")
TV   = os.path.join(APP, "timetableview")
WORK = os.path.join(ROOT, "work")
BT   = os.path.join(WORK, "build", "android-15")
JAR  = os.path.join(WORK, "platform", "android-35", "android.jar")
GSON = os.path.join(WORK, "deps", "gson-2.10.1.jar")
JKS  = os.path.join(WORK, "pack", "debug.jks")
B    = os.path.join(WORK, "build_" + GH)

AAPT2    = os.path.join(BT, "aapt2.exe")
JAVA     = r"D:\java\bin\java.exe"
JAVAC    = r"D:\java\bin\javac.exe"
D8       = os.path.join(BT, "lib", "d8.jar")
SIGN     = os.path.join(BT, "lib", "apksigner.jar")
ZIPALIGN = os.path.join(BT, "zipalign.exe")

def run(cmd):
    print(">>", os.path.basename(cmd[0]), " ".join(cmd[1:3]))
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.returncode != 0:
        print(r.stdout)
        print(r.stderr)
        raise SystemExit("FAILED step, code=" + str(r.returncode))

if os.path.exists(B): shutil.rmtree(B)
for d in ("gen", "classes", "dex", "res_app", "res_lib", "assets"):
    os.makedirs(os.path.join(B, d), exist_ok=True)

# 1. manifest
manifest = """<manifest package="cn.study.week" android:versionName="0.12" android:versionCode="12" xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-permission android:name="android.permission.INTERNET"/>
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS"/>
    <uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED"/>
    <uses-permission android:name="android.permission.VIBRATE"/>
    <uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM"/>
    <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35"/>
    <application android:networkSecurityConfig="@xml/network" android:label="一周课表" android:theme="@style/ThemeWeek"
        android:allowBackup="false" android:icon="@drawable/notebook">
        <receiver android:name="cn.study.week.ExamReceiver" android:exported="false">
            <intent-filter><action android:name="android.intent.action.BOOT_COMPLETED"/></intent-filter>
        </receiver>
        <activity android:name="cn.study.week.PortalActivity" android:exported="false"/>
        <activity android:name="cn.study.week.MainActivity" android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN"/>
                <category android:name="android.intent.category.LAUNCHER"/>
            </intent-filter>
        </activity>
    </application>
</manifest>
"""
mpath = os.path.join(B, "AndroidManifest.xml")
open(mpath, "w", encoding="utf-8").write(manifest)

# 2. copy res/assets (with package string replacement in layouts)
def copy_tree_with_replace(src, dst):
    if not os.path.isdir(src): return
    for dp, _, fs in os.walk(src):
        rel = os.path.relpath(dp, src)
        d = os.path.join(dst, rel)
        os.makedirs(d, exist_ok=True)
        for f in fs:
            p = os.path.join(dp, f)
            data = open(p, "rb").read()
            if f.endswith(".xml"):
                data = data.replace(b"com.github.xatutimetable.timetableview", PKG.encode())
            open(os.path.join(d, f), "wb").write(data)

copy_tree_with_replace(os.path.join(APP, "app", "src", "main", "res"), os.path.join(B, "res_app"))
copy_tree_with_replace(os.path.join(TV, "src", "main", "res"), os.path.join(B, "res_lib"))
copy_tree_with_replace(os.path.join(APP, "app", "src", "main", "assets"), os.path.join(B, "assets"))

app_zip = os.path.join(B, "app.zip")
lib_zip = os.path.join(B, "lib.zip")
run([AAPT2, "compile", "--dir", os.path.join(B, "res_app"), "-o", app_zip])
run([AAPT2, "compile", "--dir", os.path.join(B, "res_lib"), "-o", lib_zip])
base = os.path.join(B, "base.apk")
run([AAPT2, "link", "-o", base, "-I", JAR, "--manifest", mpath,
     "-R", app_zip, "-R", lib_zip, "-A", os.path.join(B, "assets"),
     "--java", os.path.join(B, "gen"), "--auto-add-overlay"])

# 3. R.java in both package paths
content = open(os.path.join(B, "gen", "cn", "study", "week", "R.java"), encoding="utf-8").read()
r2 = os.path.join(B, "gen", "com", "github", GH, "timetableview", "R.java")
os.makedirs(os.path.dirname(r2), exist_ok=True)
open(r2, "w", encoding="utf-8").write(content.replace("package cn.study.week;", "package " + PKG + ";"))

# 4. javac
srcs = []
for base_dir in (os.path.join(APP, "app", "src", "main", "java"),
                 os.path.join(TV, "src", "main", "java"),
                 os.path.join(B, "gen")):
    for dp, _, fs in os.walk(base_dir):
        for f in fs:
            if f.endswith(".java"): srcs.append(os.path.join(dp, f))
print("java sources:", len(srcs))
classes = os.path.join(B, "classes")
run([JAVAC, "-encoding", "UTF-8", "--release", "8",
     "-cp", os.pathsep.join([JAR, GSON]), "-d", classes] + srcs)

# 5. D8
dex_dir = os.path.join(B, "dex")
cmd = [JAVA, "-cp", D8, "com.android.tools.r8.D8", "--min-api", "26", "--lib", JAR,
       "--output", dex_dir, GSON]
for dp, _, fs in os.walk(classes):
    for f in fs:
        if f.endswith(".class"): cmd.append(os.path.join(dp, f))
run(cmd)

# 6. assemble unsigned apk (base resources + assets, plus dex)
unsigned = os.path.join(B, "unsigned.apk")
with zipfile.ZipFile(base) as zbase, zipfile.ZipFile(unsigned, "w") as zout:
    for item in zbase.infolist():
        data = zbase.read(item.filename)
        comp = zipfile.ZIP_STORED if item.filename == "resources.arsc" else zipfile.ZIP_DEFLATED
        zi = zipfile.ZipInfo(item.filename, date_time=item.date_time)
        zi.compress_type = comp
        zi.external_attr = item.external_attr
        zout.writestr(zi, data)
    for f in os.listdir(dex_dir):
        if f.endswith(".dex"):
            zout.write(os.path.join(dex_dir, f), f, compress_type=zipfile.ZIP_DEFLATED)

# 7. zipalign + sign
aligned = os.path.join(B, "aligned.apk")
run([ZIPALIGN, "-f", "4", unsigned, aligned])
run([JAVA, "-cp", SIGN, "com.android.apksigner.ApkSignerTool", "sign",
     "--ks", JKS, "--ks-key-alias", "androiddebugkey", "--ks-pass", "pass:android",
     "--key-pass", "pass:android",
     "--v1-signing-enabled", "true", "--v2-signing-enabled", "true",
     "--v3-signing-enabled", "true", "--out", OUT, aligned])
print("DONE:", OUT, os.path.getsize(OUT), "bytes")
