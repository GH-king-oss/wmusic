import base64, io, pathlib, re
from PIL import Image
root = pathlib.Path.home() / "workspace/wmusic"
cats = re.findall(r'MusicCat\("([^"]+)",\s*listOf', (root/"app/src/main/java/com/wmusic/app/Categories.kt").read_text())
expect = {35:"戏曲/传统曲艺",38:"喜庆婚礼/庆典",42:"小语种/拉美",43:"播客/有声内容",44:"白噪音/环境音",
45:"冥想/瑜伽/正念",46:"旅行/户外/露营",47:"小酒馆/微醺/清吧",48:"胎教/孕产",49:"ASMR/音效素材",
51:"短视频二创形态",52:"纯人声/合唱",53:"乐器/翻奏",33:"古典音乐"}
gradle = (root/"app/build.gradle.kts").read_text()
main = (root/"app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
for rnd in range(1,4):
    checks=[]
    checks.append(("53分类", len(cats)==53))
    for idx,name in expect.items():
        checks.append((f"{idx}映射{name}", cats[idx-1]==name))
        b=base64.b64decode((root/f"app/assets-b64/catbg_{idx:02d}.b64").read_text())
        im=Image.open(io.BytesIO(b)); im.load()
        checks.append((f"{idx}解码1044x528", im.size==(1044,528)))
        checks.append((f"{idx}清晰体积>80KB", len(b)>80000))
    checks.append(("版本0.3.268/568", 'versionName = "0.3.268"' in gradle and "versionCode = 568" in gradle))
    checks.append(("展开卡整卡Crop", "catbg_%02d" in main and "ContentScale.Crop" in main))
    checks.append(("ASMR卡名只留ASMR(代码原名保留)", cats[48]=="ASMR/音效素材"))
    bad=[n for n,ok in checks if not ok]
    print(f"第{rnd}遍 {len(checks)-len(bad)}/{len(checks)}", "全过" if not bad else f"失败{bad}")
    assert not bad
print("分类卡实验室三遍全过")
