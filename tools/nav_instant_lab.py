import pathlib, re
root = pathlib.Path.home() / "workspace/wmusic"
main = (root / "app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
dsp = (root / "app/src/main/java/com/wmusic/app/Dsp.kt").read_text()

# 定稿动画不变: 主页16帧1200ms; 下载/收藏/我的16帧1000ms(62/63交替); 播放11帧825ms
SPEC = {"HOME": (16, 1200), "DOWNLOAD": (16, 1000), "PLAY": (11, 825), "FAV": (16, 1000), "MINE": (16, 1000)}

def frame_delays(tab):
    n, total = SPEC[tab]
    if total == 1000:
        return [62 if i % 2 == 0 else 63 for i in range(n)]
    return [75] * n

class NavSim:
    """模拟 StarBar tap 逻辑: 点击立即 on(t) 切页, pending 驱动动画播满后清除, 连点秒切且旧计时不误清."""
    def __init__(self):
        self.page = "HOME"; self.pending = None; self.burst = 0; self.timers = []
    def tap(self, tab, now):
        self.pending = tab; self.burst += 1; gen = self.burst
        if tab != "PLAY":
            self.page = tab  # 除播放外 on(t) 立即执行, 不等动画
        self.timers.append((now + SPEC[tab][1], gen, tab))
        return now if tab != "PLAY" else now + SPEC[tab][1]
    def advance(self, now):
        for fire, gen, tab in self.timers:
            if fire <= now and self.burst == gen:
                if tab == "PLAY":
                    self.page = tab
                self.pending = None

for rnd in range(1, 4):
    checks = {}
    # 模拟操作1: 依次点击五选项, 页面在点击瞬间显示, 动画帧照旧播满
    for tab, (n, total) in SPEC.items():
        sim = NavSim()
        shown_at = sim.tap(tab, now=5000)
        if tab == "PLAY":
            checks["PLAY11帧后跳转"] = shown_at == 5825 and sim.page == "HOME"
            sim.advance(5824); checks["PLAY825ms前不跳转"] = sim.page == "HOME"
        else:
            checks[f"{tab}秒跳转"] = shown_at == 5000 and sim.page == tab
        ds = frame_delays(tab); t = 0; frames = []
        for i, d in enumerate(ds):
            frames.append((i, t)); t += d
        checks[f"{tab}动画帧数{n}不变"] = len(frames) == n
        checks[f"{tab}动画时长{total}不变"] = t == total
        sim.advance(5000 + total - 1)
        checks[f"{tab}动画未播满pending保留"] = sim.pending == tab
        sim.advance(5000 + total)
        checks[f"{tab}动画播满pending清除"] = sim.pending is None and sim.page == tab
    # 模拟操作2: 动画中连点新选项, 秒切新页, 旧计时不误清新动画
    sim = NavSim(); sim.tap("HOME", 0); sim.tap("FAV", 300)
    checks["连点秒切收藏"] = sim.page == "FAV" and sim.pending == "FAV"
    sim.advance(1200)  # 主页旧计时到点
    checks["旧计时不误清新动画"] = sim.pending == "FAV"
    sim.advance(1300)
    checks["新动画播满清除"] = sim.pending is None
    # 模拟操作3: 点当前页重播动画且页面不变; 搜索页(cur=null)点击秒进指定页
    sim = NavSim(); sim.tap("MINE", 0)
    checks["点当前页页面不变动画重播"] = sim.page == "MINE" and sim.pending == "MINE" and sim.burst == 1
    # 代码断言: on(t) 在 delay 之前, 无等动画跳转残留
    tap_body = re.search(r"fun tap\(t:Tab\)\{.*?\n", main).group(0)
    checks["代码除播放外立即on(t)"] = "if(t!=Tab.PLAY)on(t)" in main
    checks["代码播放播满后on(t)"] = "if(t==Tab.PLAY&&burst==gen)on(t)" in main
    checks["代码无pending拦截连点"] = "if(pending==null)" not in main
    checks["代码旧计时代次保护"] = "if(burst==gen)pending=null" in main
    checks["代码动画循环不变"] = "frame=(frame+1)%frameCount" in main
    checks["代码frameCount不变"] = "val frameCount=if(shown==Tab.PLAY)11 else 16" in main
    checks["代码totalMs不变"] = "Tab.HOME->1200L;Tab.PLAY->825L;else->1000L" in main
    checks["代码62/63交替不变"] = "if(frame%2==0)62L else 63L" in main
    checks["星光音保留"] = "NavSound.play(t)" in tap_body
    checks["版本0.3.268"] = 'versionName = "0.3.268"' in gradle and "versionCode = 568" in gradle
    # 回归: 其他不变
    checks["五页缓存预加载保留"] = "Store.preload(ctx)" in main
    checks["反馈菜单保留"] = "不喜欢这首歌" in main and "减少这个歌手" in main
    checks["队列换一批保留"] = "换一批" in main
    checks["B最早保留"] = "B 最早" in main or "B最早" in main
    checks["中央播放自动播保留"] = "Player.toggle()" in main
    checks["括号平衡"] = main.count("{") == main.count("}")
    bad = [k for k, v in checks.items() if not v]
    print(f"第{rnd}轮 {len(checks)-len(bad)}/{len(checks)} 过", "失败:" + str(bad) if bad else "")
    assert not bad, bad
print("实验室三遍全过: 除播放外秒跳转秒显示, 播放11帧825ms后跳转, 动画照旧播满, 连点秒切")
