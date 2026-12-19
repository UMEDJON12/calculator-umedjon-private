#!/usr/bin/env python3
"""Build, test, align and sign the APK, without Gradle or third-party runtime deps."""
import os, pathlib, subprocess, sys, shutil, zipfile, hashlib, json, xml.etree.ElementTree as ET
ROOT=pathlib.Path(__file__).resolve().parents[1]
os.chdir(ROOT)
CONFIG=dict(line.strip().split('=',1) for line in (ROOT/'version.properties').read_text().splitlines() if '=' in line and not line.startswith('#'))
TOOL=ROOT/'offline-tools'
SDK=pathlib.Path(os.environ.get('ANDROID_SDK_ROOT',os.environ.get('ANDROID_HOME',str(TOOL))))
PLATFORM=SDK/'platforms/android-36/android.jar'
BT=SDK/'build-tools/36.0.0'
JAVA=shutil.which('java')
if not JAVA:sys.exit('JDK 17+ with the jdk.compiler module is required; java was not found.')
if not PLATFORM.exists() or not (BT/'lib/d8.jar').exists():sys.exit('Android SDK platform 36 and build-tools 36.0.0 are required. See README_RU.md. Set ANDROID_SDK_ROOT or use bundled offline-tools on Linux x86_64.')
EXE='.exe' if os.name=='nt' else ''
def run(*args):subprocess.run([str(a) for a in args],check=True)
build=ROOT/'build/manual'
if build.exists():shutil.rmtree(build)
for d in ['classes','test-classes','dex','gen']: (build/d).mkdir(parents=True)
src=ROOT/'app/src/main'
# Unit checks are mandatory for a release build.
test_sources=[src/'java/tj/umedjon/calculator'/name for name in ['CalculatorEngine.java','VoiceExpression.java','KeySound.java','DigitSound.java','UpdateSpec.java','UpdateTransport.java']]+sorted((ROOT/'tests').glob('*.java'))
json_jar=ROOT/'test-tools/json-tests-20240303.jar'
run(JAVA,'com.sun.tools.javac.Main','-encoding','UTF-8','-source','8','-target','8','-Xlint:-options','-cp',json_jar,'-d',build/'test-classes',*test_sources)
for name in ['EngineTest','VoiceExpressionTest','KeySoundTest','DigitSoundTest','UpdateSpecTest','UpdateTransportTests']:
 run(JAVA,'-cp',str(build/'test-classes')+os.pathsep+str(json_jar),'tj.umedjon.calculator.'+name)
run(BT/('aapt2'+EXE),'compile','--dir',src/'res','-o',build/'resources.zip')
ET.register_namespace('android','http://schemas.android.com/apk/res/android')
tree=ET.parse(src/'AndroidManifest.xml'); manifest=tree.getroot(); ns='{http://schemas.android.com/apk/res/android}'
manifest.set('package',CONFIG['applicationId']);manifest.set(ns+'versionCode',CONFIG['versionCode']);manifest.set(ns+'versionName',CONFIG['versionName'])
sdk=ET.Element('uses-sdk');sdk.set(ns+'minSdkVersion',CONFIG['minSdk']);sdk.set(ns+'targetSdkVersion',CONFIG['targetSdk']);manifest.insert(0,sdk)
tree.write(build/'AndroidManifest.xml',encoding='utf-8',xml_declaration=True)
run(BT/('aapt2'+EXE),'link','-o',build/'base.apk','-I',PLATFORM,'--manifest',build/'AndroidManifest.xml','--java',build/'gen',build/'resources.zip')
java_files=sorted((src/'java').rglob('*.java'))+sorted((build/'gen').rglob('*.java'))
run(JAVA,'com.sun.tools.javac.Main','-encoding','UTF-8','-source','8','-target','8','-Xlint:-options','-classpath',PLATFORM,'-d',build/'classes',*java_files)
with zipfile.ZipFile(build/'classes.jar','w',zipfile.ZIP_DEFLATED) as z:
 for p in sorted((build/'classes').rglob('*.class')):z.write(p,p.relative_to(build/'classes').as_posix())
run(JAVA,'-cp',BT/'lib/d8.jar','com.android.tools.r8.D8','--release','--min-api','24','--lib',PLATFORM,'--output',build/'dex',build/'classes.jar')
with zipfile.ZipFile(build/'base.apk','a',zipfile.ZIP_DEFLATED) as z:
 for p in (build/'dex').glob('*.dex'):z.write(p,p.name)
run(BT/('zipalign'+EXE),'-f','-P','16','4',build/'base.apk',build/'aligned.apk')
props={}
for line in (ROOT/'signing/signing.properties').read_text().splitlines():
 if '=' in line and not line.startswith('#'):k,v=line.split('=',1);props[k]=v
# Passwords are passed through the child environment, never as command line arguments.
env=dict(os.environ,UMEDJON_STORE_PASSWORD=props['storePassword'],UMEDJON_KEY_PASSWORD=props['keyPassword'])
out=ROOT/'dist';out.mkdir(exist_ok=True)
apk=out/('Calculator-UMEDJON-'+CONFIG['versionName']+'.apk')
subprocess.run([JAVA,'-jar',str(BT/'lib/apksigner.jar'),'sign','--ks',str(ROOT/props['storeFile']),'--ks-key-alias',props['keyAlias'],'--ks-pass','env:UMEDJON_STORE_PASSWORD','--key-pass','env:UMEDJON_KEY_PASSWORD','--v1-signing-enabled','true','--v2-signing-enabled','true','--v3-signing-enabled','true','--v4-signing-enabled','false','--out',str(apk),str(build/'aligned.apk')],env=env,check=True)
run(JAVA,'-jar',BT/'lib/apksigner.jar','verify','--verbose','--print-certs',apk)
run(BT/('zipalign'+EXE),'-c','-P','16','4',apk)
digest=hashlib.sha256(apk.read_bytes()).hexdigest()
(out/(apk.name+'.sha256')).write_text(digest+'  '+apk.name+'\n')
print('APK:',apk,'\nSHA-256:',digest)
