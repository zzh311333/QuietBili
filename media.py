"""Fetch pinned Android libraries into the ignored build directory."""
import concurrent.futures,subprocess,zipfile,pathlib,hashlib
root=pathlib.Path('build/media')
root.mkdir(exist_ok=True,parents=True)
google='https://dl.google.com/dl/android/maven2/'
central='https://repo.maven.apache.org/maven2/'
coords=['androidx.media3:media3-'+a+':1.5.1:aar' for a in 'exoplayer common container datasource decoder extractor database'.split()]+[
'androidx.core:core:1.8.0:aar','androidx.annotation:annotation:1.3.0:jar','androidx.collection:collection:1.2.0:jar',
'androidx.exifinterface:exifinterface:1.3.6:aar','androidx.versionedparcelable:versionedparcelable:1.1.1:aar',
'androidx.concurrent:concurrent-futures:1.1.0:jar','androidx.lifecycle:lifecycle-common:2.3.1:jar',
'com.google.guava:guava:33.3.1-android:jar','com.google.guava:failureaccess:1.0.2:jar']
def get(coord):
 group,artifact,version,ext=coord.split(':')
 name=f'{artifact}-{version}.{ext}'
 file=root/name
 base=google if group.startswith('androidx') else central
 url=base+group.replace('.','/')+'/'+artifact+'/'+version+'/'+name
 if not file.exists() or not zipfile.is_zipfile(file):
  subprocess.run(['curl.exe','-fsSL','--max-time','100','--retry','2',url,'-o',str(file)],check=True)
 digest=hashlib.sha256(file.read_bytes()).hexdigest()
 if digest+' '+name not in pathlib.Path('media.sha256').read_text().splitlines():
  raise ValueError('Checksum mismatch: '+name)
 if ext=='aar':
  with zipfile.ZipFile(file) as z:
   file.with_suffix('.jar').write_bytes(z.read('classes.jar'))
   if artifact in ('core','media3-exoplayer'):
    for x in z.namelist():
     if x.startswith('res/'): z.extract(x,root/artifact)
 return digest+' '+name
with concurrent.futures.ThreadPoolExecutor(6) as pool:
 rows=list(pool.map(get,coords))
(root/'jars.txt').write_text('\n'.join(str(root/pathlib.Path(row.split()[1]).with_suffix('.jar')) for row in rows))
