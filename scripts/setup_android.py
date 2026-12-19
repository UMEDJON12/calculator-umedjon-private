#!/usr/bin/env python3
"""Fetch pinned original Google SDK packages for scripts/build.py. Requires internet once."""
import pathlib,sys,platform,urllib.request,zipfile,hashlib,shutil,os,concurrent.futures
ROOT=pathlib.Path(__file__).resolve().parents[1]
HOST=platform.system()
TABLE={
 'Linux':('build-tools_r36_linux.zip','sha1','b0b6376977657e8ad9b969bacf4093601da2c6fb'),
 'Darwin':('build-tools_r36_macosx.zip','sha1','199ae0047ee61e842f8ee0c6d3918e44fb9a1f83'),
 'Windows':('build-tools_r36_windows.zip','sha1','f16ccffd34de8790dede813a6c7d8e2c11a27b50')
}
if HOST not in TABLE:sys.exit('Unsupported host: '+HOST)
CACHE=ROOT/'.download-sdk';CACHE.mkdir(exist_ok=True)
ITEMS=[('platform-36_r02.zip','sha1','2c1a80dd4d9f7d0e6dd336ec603d9b5c55a6f576'),TABLE[HOST]]
def fetch(item):
 name,algorithm,digest=item;p=CACHE/name
 if not p.exists():
  print('Downloading',name,flush=True)
  with urllib.request.urlopen('https://dl.google.com/android/repository/'+name,timeout=300) as r,p.open('wb') as f:shutil.copyfileobj(r,f)
 h=hashlib.new(algorithm)
 with p.open('rb') as f:
  for b in iter(lambda:f.read(1024*1024),b''):h.update(b)
 if h.hexdigest()!=digest:sys.exit('Checksum mismatch: '+name+'; delete this cached ZIP and retry.')
 dest=CACHE/(name+'.extracted')
 if dest.exists():shutil.rmtree(dest)
 with zipfile.ZipFile(p) as z:
  for i in z.infolist():
   target=(dest/i.filename).resolve()
   if not target.is_relative_to(dest.resolve()):raise RuntimeError('Unsafe archive path')
  z.extractall(dest)
  for i in z.infolist():
   if os.name!='nt' and i.external_attr>>16:os.chmod(dest/i.filename,i.external_attr>>16)
 return dest
with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:dirs=list(pool.map(fetch,ITEMS))
for source,relative in [(dirs[0]/'android-36','platforms/android-36'),(dirs[1]/'android-16','build-tools/36.0.0')]:
 target=ROOT/'offline-tools'/relative
 if not source.exists():
  # Some platform packages have a versioned top-level directory.
  choices=[d for d in source.parent.iterdir() if d.is_dir()]
  if len(choices)!=1:sys.exit('Unexpected SDK layout: '+str(source.parent))
  source=choices[0]
 shutil.copytree(source,target,dirs_exist_ok=True)
print('SDK ready. Run: python3 scripts/build.py')
