#!/usr/bin/env python3
"""Build manuel R7 Winter Arc 2.13 (Kotlin natif, aucune dependance AndroidX).

Sans Gradle : aapt2 + compilateur Kotlin + d8 + zipalign (+ apksigner si une
cle est fournie). Aucun chemin personnel et aucun secret dans ce script :
tout se configure par variables d'environnement.

Variables requises :
  ANDROID_HOME          SDK Android (build-tools 35.0.0, platform android-35)
  JAVA_HOME             JDK 17
  KOTLIN_HOME           dossier Kotlin (lib/kotlin-compiler.jar + lib/kotlin-stdlib.jar)
                        ou, a la place : KOTLIN_COMPILER_JAR et KOTLIN_STDLIB_JAR

Variables optionnelles (signature avec TA propre cle) :
  R7_KEYSTORE, R7_KEYSTORE_PASSWORD, R7_KEY_ALIAS, R7_KEY_PASSWORD
  Sans elles, l'APK produit dans build/ n'est pas signe.

NE JAMAIS publier ta cle de signature ni ses mots de passe dans un depot.
"""
import os, glob, subprocess, shutil, sys, zipfile

ROOT = os.path.dirname(os.path.abspath(__file__))
ANDROID_HOME = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
JAVA_HOME = os.environ.get('JAVA_HOME')
if not ANDROID_HOME or not JAVA_HOME:
    sys.exit('Definir ANDROID_HOME (SDK Android) et JAVA_HOME (JDK 17).')
BT = os.path.join(ANDROID_HOME, 'build-tools', '35.0.0')
JAVA = os.path.join(JAVA_HOME, 'bin', 'java')
ANDROID_JAR = os.path.join(ANDROID_HOME, 'platforms', 'android-35', 'android.jar')

KOTLIN_HOME = os.environ.get('KOTLIN_HOME')
compiler = os.environ.get('KOTLIN_COMPILER_JAR') or (
    os.path.join(KOTLIN_HOME, 'lib', 'kotlin-compiler.jar') if KOTLIN_HOME else None)
stdlib = os.environ.get('KOTLIN_STDLIB_JAR') or (
    os.path.join(KOTLIN_HOME, 'lib', 'kotlin-stdlib.jar') if KOTLIN_HOME else None)
if not compiler or not stdlib or not os.path.isfile(compiler) or not os.path.isfile(stdlib):
    sys.exit('Definir KOTLIN_HOME, ou KOTLIN_COMPILER_JAR et KOTLIN_STDLIB_JAR.')

OUT_DIR = os.path.join(ROOT, 'build')
OUT = os.path.join(OUT_DIR, 'R7-Winter-Arc-v2.13.apk')
W = os.path.join(OUT_DIR, 'work')
shutil.rmtree(W, ignore_errors=True)
os.makedirs(os.path.join(W, 'flat')); os.makedirs(os.path.join(W, 'classes'))
os.makedirs(os.path.join(W, 'dex')); os.makedirs(OUT_DIR, exist_ok=True)
ENV = dict(os.environ, JAVA_HOME=JAVA_HOME,
           PATH=os.path.join(JAVA_HOME, 'bin') + ':' + os.environ.get('PATH', ''))

def run(cmd):
    print('+', ' '.join(cmd[:8]), '...' if len(cmd) > 8 else '')
    r = subprocess.run(cmd, capture_output=True, text=True, env=ENV)
    if r.returncode != 0:
        print(r.stdout[-4000:]); print(r.stderr[-4000:])
        sys.exit(f'FAILED rc={r.returncode}: {cmd[0]}')
    if r.stdout.strip(): print(r.stdout[-2000:])
    return r

# aapt2 compile + link
run([os.path.join(BT, 'aapt2'), 'compile', '--dir',
     os.path.join(ROOT, 'app/src/main/res'), '-o', os.path.join(W, 'flat/res.zip')])
run([os.path.join(BT, 'aapt2'), 'link', '-o', os.path.join(W, 'unsigned.apk'),
     '-I', ANDROID_JAR,
     '--manifest', os.path.join(ROOT, 'app/src/main/AndroidManifest.xml'),
     '--min-sdk-version', '26', '--target-sdk-version', '35',
     '--version-code', '23', '--version-name', '2.13',
     os.path.join(W, 'flat/res.zip')])

# compile Kotlin
sources = sorted(glob.glob(os.path.join(
    ROOT, 'app/src/main/java/com/r7winterarc/app/*.kt')))
print('sources:', [os.path.basename(s) for s in sources])
run([JAVA, '-Xmx512m', '-cp', compiler,
     'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
     '-classpath', ':'.join([ANDROID_JAR, stdlib]),
     '-d', os.path.join(W, 'classes'), '-jvm-target', '17',
     '-no-stdlib', '-no-reflect'] + sources)

# d8 : classes app + stdlib Kotlin
class_files = glob.glob(os.path.join(W, 'classes/**/*.class'), recursive=True)
print('class files:', len(class_files))
run([os.path.join(BT, 'd8'), '--lib', ANDROID_JAR, '--min-api', '26',
     '--output', os.path.join(W, 'dex')] + class_files + [stdlib])

with zipfile.ZipFile(os.path.join(W, 'unsigned.apk')) as zin, \
     zipfile.ZipFile(os.path.join(W, 'assembled.apk'), 'w', zipfile.ZIP_DEFLATED) as zout:
    for item in zin.infolist():
        zout.writestr(item, zin.read(item.filename))
    for i, name in enumerate(sorted(os.listdir(os.path.join(W, 'dex'))), start=1):
        arc = 'classes.dex' if i == 1 else f'classes{i}.dex'
        zout.write(os.path.join(W, 'dex', name), arc)

run([os.path.join(BT, 'zipalign'), '-f', '-p', '4',
     os.path.join(W, 'assembled.apk'), os.path.join(W, 'aligned.apk')])

keystore = os.environ.get('R7_KEYSTORE')
if keystore:
    run([os.path.join(BT, 'apksigner'), 'sign', '--ks', keystore,
         '--ks-pass', 'pass:' + os.environ.get('R7_KEYSTORE_PASSWORD', ''),
         '--ks-key-alias', os.environ.get('R7_KEY_ALIAS', ''),
         '--key-pass', 'pass:' + os.environ.get('R7_KEY_PASSWORD', ''),
         '--out', OUT, os.path.join(W, 'aligned.apk')])
    run([os.path.join(BT, 'apksigner'), 'verify', '--verbose', '--print-certs', OUT])
else:
    shutil.copy(os.path.join(W, 'aligned.apk'), OUT)
    print('ATTENTION : APK non signe (definir R7_KEYSTORE etc. pour signer).')

run([os.path.join(BT, 'aapt2'), 'dump', 'badging', OUT])
print('APK:', OUT, os.path.getsize(OUT), 'bytes')
print('BUILD OK')
