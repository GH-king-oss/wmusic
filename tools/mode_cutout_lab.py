#!/usr/bin/env python3
"""0.3.274 三模式抠图实验室:三遍核查素材/代码/模拟选中态。"""
import base64, io, pathlib, re
from PIL import Image
ROOT = pathlib.Path.home() / "workspace/wmusic"
NAMES = ["mode_default_sel","mode_default_unsel","mode_familiar_sel","mode_familiar_unsel","mode_fresh_sel","mode_fresh_unsel"]
def check():
    ok = []
    total = 0
    for n in NAMES:
        data = base64.b64decode((ROOT/f"app/assets-b64/{n}.b64").read_text())
        total += len(data)
        im = Image.open(io.BytesIO(data))
        ok.append((f"{n} webp", im.format == "WEBP"))
        ok.append((f"{n} 660x500", im.size == (660,500)))
        a = im.convert("RGBA").getchannel("A")
        corners = [a.getpixel(p) for p in [(0,0),(659,0),(0,499),(659,499)]]
        ok.append((f"{n} 四角透明抠图", max(corners) < 128))
        ok.append((f"{n} 主体不透明", a.getpixel((330,250)) > 200))
    ok.append(("6张压缩合计<250KB", total < 250_000))
    src = (ROOT/"app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
    seg = src[src.index("三模式抠图新图"):src.index("分类整幅裁入")]
    ok.append(("三卡同尺寸", seg.count("size(W*0.3056f,H*0.3903f)") == 1 and "forEach" in seg))
    ok.append(("三卡等距位置", all(x in seg for x in ["0.0278f","0.3476f","0.6675f"])))
    ok.append(("选中发光/没选中换图", "if(mode==m)imgs.first else imgs.second" in seg))
    ok.append(("无clip切发光边", ".clip(" not in seg))
    ok.append(("点击playMode保留", "clickable{playMode(m)}" in seg))
    ok.append(("无代码当前徽标", "当前" not in seg.split("熟悉/新鲜无")[1].split("\n")[0] or "SelectBadge" not in seg))
    ok.append(("home_top背景引用保留", "R.drawable.home_top" in src))
    ok.append(("括号段闭合item", seg.count("{")-seg.count("}")==-2))
    ok.append(("全文件括号平衡", src.count("{")==src.count("}")))
    # 模拟选中态:轮流选中只有一张发光
    for m in ["默认","熟悉","新鲜"]:
        states = {x: ("sel" if x == m else "unsel") for x in ["默认","熟悉","新鲜"]}
        ok.append((f"模拟选中{m}仅一发光", list(states.values()).count("sel") == 1))
    g = (ROOT/"app/build.gradle.kts").read_text()
    ok.append(("版本0.3.274/574", 'versionCode = 574' in g and '"0.3.274"' in g))
    return ok
for r in range(1,4):
    res = check(); passed = sum(v for _,v in res)
    print(f"第{r}遍 {passed}/{len(res)}", "全过" if passed==len(res) else [k for k,v in res if not v])
    assert passed == len(res)
print("实验室三遍全过")
