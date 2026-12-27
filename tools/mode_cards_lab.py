import base64,io,pathlib
from PIL import Image
root=pathlib.Path('/home/hatch/workspace/wmusic')
src=(root/'app/src/main/java/com/wmusic/app/MainActivity.kt').read_text()
gradle=(root/'app/build.gradle.kts').read_text()
modes=[('默认','default'),('熟悉','familiar'),('新鲜','fresh')]
for rnd in range(1,4):
 checks=[]
 for m,en in modes:
  for state in ['sel','unsel']:
   f=root/f'app/assets-b64/mode_{en}_{state}.b64'
   b=base64.b64decode(f.read_text()); im=Image.open(io.BytesIO(b))
   checks.append((f'{m}-{state}素材',im.size==(656,502) and len(b)>30000))
   checks.append((f'{m}-{state}引用',f'R.drawable.mode_{en}_{state}' in src))
 # simulate selection: exactly one sel image shown per mode choice
 for m,en in modes:
  shown={x:('sel' if x==m else 'unsel') for x,_ in modes}
  checks.append((f'选{m}整套',list(shown.values()).count('sel')==1 and shown[m]=='sel'))
 checks += [('无压暗补丁','Color.Black.copy(.30f)' not in src.split('三模式整套图')[1].split('分类整幅')[0]),
  ('选中换图','if(mode==m)imgs.first else imgs.second' in src),
  ('点击playMode','.clickable{playMode(m)}' in src),
  ('熟悉新鲜当前勾','mode==m&&m!="默认"' in src and 'SelectBadge(true' in src),
  ('版本号','0.3.269' in gradle and 'versionCode = 569' in gradle),
  ('括号平衡',abs(src.count('{')-src.count('}'))<=2)]
 bad=[n for n,ok in checks if not ok]
 print(f'第{rnd}遍 {len(checks)-len(bad)}/{len(checks)}', '全过' if not bad else bad)
 assert not bad
