from pathlib import Path
import xml.etree.ElementTree as ET,subprocess
def put(file,s): Path(file).write_text(s,encoding='utf8')
Path('build').mkdir(exist_ok=True)
s=Path('artwork/B3.svg').read_text().replace('<svg ','<svg xmlns:xlink="http://www.w3.org/1999/xlink" ').replace(' href=', ' xlink:href=')
put('build/foreground.svg',s)
ns='xmlns:android="http://schemas.android.com/apk/res/android"'
mono=f'<vector {ns} android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">'
for p in ET.fromstring(s).findall('.//{*}g/{*}path'):
 style='android:fillColor="#ffffff"' if 'stroke' not in p.attrib else 'android:strokeColor="#ffffff" android:strokeLineCap="round" android:strokeWidth="'+p.get('stroke-width')+'"'
 mono+='\n<path '+style+' android:pathData="'+p.get('d')+'"/>'
put('res/drawable/moon_tv_mono.xml',mono+'</vector>')
for v in [26,33]:
 m='<monochrome android:drawable="@drawable/moon_tv_mono"/>' if v==33 else ''
 put(f'res/mipmap-anydpi-v{v}/ic_launcher.xml',f'<adaptive-icon {ns}><background android:drawable="@color/midnight"/><foreground android:drawable="@drawable/moon_tv"/>{m}</adaptive-icon>')
put('res/values/icon.xml','<resources><color name="midnight">#070A10</color></resources>')
head=s.split('<defs>')[0]
defs=s.split('<defs>')[1].split('</defs>')[0]
body=s.split('</defs>')[1].split('</svg>')[0]
def tile(i,r):
 return f'<clipPath id="clip{i}"><rect x="18" y="18" width="72" height="72" rx="{r}"/></clipPath><g clip-path="url(#clip{i})"><rect width="108" height="108" fill="#070a10"/>'+body+'</g>'
put('build/b3fallback.svg',head.replace('0 0 108 108','18 18 72 72')+'<defs>'+defs+'</defs>'+tile(0,17)+'</svg>')
put('build/b3preview.svg',head.replace('0 0 108 108','0 0 204 108').replace('width="108"','width="204"')+'<defs>'+defs+'</defs><rect width="204" height="108" fill="#e7ebf0"/>'+tile(1,17)+'<g transform="translate(96 0)">'+tile(2,36)+'</g></svg>')
jobs=[('build/foreground.svg','res/drawable-xxxhdpi/moon_tv.png',432),('build/b3preview.svg','B3-preview.png',612)]+[('build/b3fallback.svg',f'res/mipmap-{d}dpi/ic_launcher.png',w) for d,w in zip(['m','h','xh','xxh','xxxh'],[48,72,96,144,192])]
cmds=''.join(f'file-open:{src};export-filename:{dst};export-width:{w};export-do;file-close\n' for src,dst,w in jobs)
subprocess.run(['inkscape.com','--shell'],input=cmds+'quit\n',text=True,check=True)
for _,dst,w in jobs: assert int.from_bytes(Path(dst).read_bytes()[16:20],'big')==w
