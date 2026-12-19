#!/usr/bin/env python3
"""Build a separate platform-only instrumentation APK. Install alongside the release."""
import pathlib,subprocess,zipfile,os,shutil
root=pathlib.Path(__file__).resolve().parents[1];sdk=pathlib.Path(os.environ.get('ANDROID_SDK_ROOT',os.environ.get('ANDROID_HOME',str(root/'offline-tools'))));bt=sdk/'build-tools/36.0.0';jar=sdk/'platforms/android-36/android.jar';d=root/'build/device-test';d.mkdir(parents=True,exist_ok=True);(d/'classes').mkdir(exist_ok=True);(d/'dex').mkdir(exist_ok=True)
def run(*a,**kw):subprocess.run([str(v) for v in a],check=True,**kw)
(d/'AndroidManifest.xml').write_text('''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="tj.umedjon.calculator.tests"><uses-sdk android:minSdkVersion="24" android:targetSdkVersion="36"/><instrumentation android:name="tj.umedjon.calculator.tests.AccessibilitySmoke" android:targetPackage="tj.umedjon.calculator"/><application android:label="Calculator private tests"/></manifest>''')
run('java','com.sun.tools.javac.Main','-encoding','UTF-8','-source','8','-target','8','-Xlint:-options','-cp',jar,'-d',d/'classes',root/'tests/android/AccessibilitySmoke.java')
with zipfile.ZipFile(d/'classes.jar','w') as z:
 for p in (d/'classes').rglob('*.class'):z.write(p,p.relative_to(d/'classes').as_posix())
run('java','-cp',bt/'lib/d8.jar','com.android.tools.r8.D8','--min-api','24','--lib',jar,'--output',d/'dex',d/'classes.jar')
exe='.exe' if os.name=='nt' else ''
run(bt/('aapt2'+exe),'link','-o',d/'base.apk','-I',jar,'--manifest',d/'AndroidManifest.xml')
with zipfile.ZipFile(d/'base.apk','a',zipfile.ZIP_DEFLATED) as z:z.write(d/'dex/classes.dex','classes.dex')
run(bt/('zipalign'+exe),'-f','4',d/'base.apk',d/'aligned.apk')
p=dict(l.split('=',1) for l in (root/'signing/signing.properties').read_text().splitlines() if '=' in l)
run('java','-jar',bt/'lib/apksigner.jar','sign','--ks',root/p['storeFile'],'--ks-key-alias',p['keyAlias'],'--ks-pass','env:TEST_STORE','--key-pass','env:TEST_KEY','--out',d/'device-test.apk',d/'aligned.apk',env=dict(os.environ,TEST_STORE=p['storePassword'],TEST_KEY=p['keyPassword']))
print(d/'device-test.apk')
