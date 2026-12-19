#!/usr/bin/env python3
"""Optional Gradle wrapper alternative; manual scripts/build.py needs no Gradle."""
import pathlib,urllib.request,shutil,zipfile,subprocess,sys,os,hashlib
root=pathlib.Path(__file__).resolve().parents[1];cache=root/'.gradle-bootstrap';cache.mkdir(exist_ok=True)
version='8.13';name='gradle-'+version+'-bin.zip';p=cache/name
url='https://services.gradle.org/distributions/'+name
if not p.exists():
 with urllib.request.urlopen(url,timeout=300) as r,p.open('wb') as w:shutil.copyfileobj(r,w)
expected=urllib.request.urlopen(url+'.sha256',timeout=60).read().decode().strip().split()[0]
if hashlib.sha256(p.read_bytes()).hexdigest()!=expected:sys.exit('Gradle checksum mismatch')
d=cache/('gradle-'+version)
if not d.exists():
 with zipfile.ZipFile(p) as z:z.extractall(cache)
exe=d/'bin'/('gradle.bat' if os.name=='nt' else 'gradle')
if os.name!='nt':exe.chmod(0o755)
sys.exit(subprocess.run([str(exe)]+sys.argv[1:],cwd=root).returncode)
