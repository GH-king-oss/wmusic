import pathlib, re
root = pathlib.Path.home() / "workspace/wmusic"
main = (root / "app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()

# 0.3.238白色菜单时期真机好用的点击几何(逐项对比恢复):(x,y,w,h)
REF = {
    "反馈": (0.825, 0.002, 0.08, 0.055),
    "音效": (0.035, 0.905, 0.115, 0.075),
    "模式": (0.155, 0.905, 0.115, 0.075),
    "下载": (0.280, 0.905, 0.115, 0.075),
    "播放": (0.435, 0.900, 0.13, 0.085),
    "收藏": (0.620, 0.905, 0.115, 0.075),
    "队列": (0.760, 0.905, 0.115, 0.075),
}
# 图标中心(定稿素材实测):六键cx与图标y中心,反馈⋮中心
ICON = {"音效": (0.092, 0.94), "模式": (0.210, 0.94), "下载": (0.334, 0.94),
        "播放": (0.500, 0.94), "收藏": (0.678, 0.94), "队列": (0.813, 0.94),
        "反馈": (0.865, 0.030)}

def parse_zone(action):
    idx = main.index(action)
    ms = list(re.finditer(r"Box\(Modifier\.offset\(x=W\*([\d.]+)f,y=H\*([\d.]+)f\)\.size\(W\*([\d.]+)f,H\*([\d.]+)f\)", main[:idx]))
    m = ms[-1] if ms else None
    assert m, action
    return tuple(float(x) for x in m.groups())

zones = {
    "反馈": parse_zone("showFeedbackMenu=true"),
    "音效": parse_zone("showFx=true"),
    "队列": parse_zone("showQueue=true"),
}
# 其余四键按声明顺序解析控制栏offset Box
ctl = re.findall(r"Box\(Modifier\.offset\(x=W\*([\d.]+)f,y=H\*(0\.90[\d]*)f\)\.size\(W\*([\d.]+)f,H\*([\d.]+)f\)", main)
assert len(ctl) == 6, ctl
for name, z in zip(["音效", "模式", "下载", "播放", "收藏", "队列"], ctl):
    zones[name] = tuple(float(x) for x in z)

def hit(z, x, y):
    return z[0] <= x < z[0] + z[2] and z[1] <= y < z[1] + z[3]

for rnd in range(1, 4):
    checks = {}
    # 1 功能:几何与238逐项一致,无zIndex扩区残留,弹窗深紫存在
    checks["几何=238"] = all(zones[k] == REF[k] for k in REF)
    play = main[main.index("fun PlayPage"):]
    checks["无zIndex点击层"] = "zIndex(10f)" not in play and "zIndex(20f)" not in play and "zIndex(6f)" not in play
    checks["反馈在顶部原位"] = main.index("showFeedbackMenu=true") < main.index("动态歌名/歌手/专辑叠加素材标题区")
    checks["音效面板直出"] = "Image(painterResource(R.drawable.fx_panel)" in main
    checks["深紫弹窗保留"] = main.count("Color(0xFF160B38)") >= 4 and "AlertDialog" not in main
    checks["版本0.3.256"] = 'versionName = "0.3.256"' in gradle and "versionCode = 556" in gradle
    # 2 模拟点击:图标中心只命中本键;全屏网格任意点至多命中一键(零串键)
    for name, (cx, cy) in ICON.items():
        hits = [k for k, z in zones.items() if hit(z, cx, cy)]
        checks[f"中心命中{name}"] = hits == [name]
    overlap = 0
    for ix in range(201):
        for iy in range(401):
            x, y = ix / 200, iy / 400
            if sum(1 for z in zones.values() if hit(z, x, y)) > 1:
                overlap += 1
    checks["网格零重叠"] = overlap == 0
    # 3 多分辨率坐标模拟:像素中心落本键区
    for (w, h) in [(1080, 2400), (1260, 2800), (720, 1600)]:
        for name, (cx, cy) in ICON.items():
            z = zones[name]
            assert z[0] * w <= cx * w < (z[0] + z[2]) * w and z[1] * h <= cy * h < (z[1] + z[3]) * h, (w, name)
    checks["括号平衡"] = main.count("{") == main.count("}")
    bad = [k for k, v in checks.items() if not v]
    print(f"第{rnd}轮 {len(checks)-len(bad)}/{len(checks)} 过", "失败:" + str(bad) if bad else "",
          "音效区", zones["音效"], "队列区", zones["队列"], "反馈区", zones["反馈"])
    assert not bad
print("实验室三遍全过:音效/反馈/队列各归其位,零串键")
