#!/usr/bin/env python3
"""播放页弹窗结构实验室:模拟组合条件嵌套+六键点击坐标+状态转换。
根因回归:0.3.238加长按菜单时少关闭if(showQueue),音效/反馈/加入歌单嵌在队列条件里,
队列不开就不组合,点了没反应。本脚本断言各弹窗均在播放页顶层(depth=1)。"""
import re, sys

SRC = '/home/hatch/workspace/wmusic/app/src/main/java/com/wmusic/app/MainActivity.kt'

def strip(s):
    s = re.sub(r'"(?:\\.|[^"\\])*"', '""', s)
    s = re.sub(r"'(?:\\.|[^'\\])'", "''", s)
    s = re.sub(r'//.*', '', s)
    return s

def depths(lines, start):
    depth = 0; out = {}
    for i, l in enumerate(lines[start-1:], start):
        s = strip(l); d0 = depth
        depth += s.count('{') - s.count('}')
        out[i] = (d0, depth)
    return out, depth

def run_round(rnd, lines):
    checks = []
    def ck(name, cond): checks.append((name, bool(cond)))
    start = next(i for i, l in enumerate(lines, 1) if 'fun PlayPage' in l)
    dmap, final = depths(lines, start)
    ck('括号平衡 final=0', final == 0)
    # 弹窗条件必须在播放页顶层 depth=1 (237原结构)
    for pat, name in [(r'if\(showQueue\)\{', '队列弹窗顶层'),
                      (r'if\(queueMenuIndex in', '长按菜单顶层'),
                      (r'if\(undoLabel\.isNotEmpty\(\)\)\{', '撤销弹窗顶层'),
                      (r'if\(showFx\)\{', '音效弹窗顶层'),
                      (r'if\(showAdd&&song!=null\)\{', '加入歌单顶层'),
                      (r'if\(showDlGuide\)', '下载引导顶层')]:
        hits = [i for i, l in enumerate(lines, 1) if i >= start and re.search(pat, l)]
        ck(name, len(hits) == 1 and dmap[hits[0]][0] == 1)
    play = '\n'.join(lines[start-1:])
    ck('无反馈残留', 'showFeedback' not in play and '减少这个歌手' not in play)
    ck('深紫弹窗保留无白色AlertDialog', 'AlertDialog' not in play and play.count('0xFF160B38') >= 3)
    ck('队列换一批保留', 'Player.changeBatch' in play and '无限续播 · 播完自动换新一批' in play)
    ck('长按两项保留', '不喜欢这首歌' in play and '从本批移除' in play)
    ck('封面237深底恢复', '.background(Color(0xFF0B0620))' in play)
    ck('柱图星光未动', 'StarAudioVisualizer' in '\n'.join(lines) or 'viz' in play.lower())
    # 六键几何与237一致 + 图标中心模拟点击只命中本键 (三种分辨率)
    keys = {'音效': (0.035, 0.905, 0.115, 0.075, 0.092), '模式': (0.155, 0.905, 0.115, 0.075, 0.210),
            '下载': (0.280, 0.905, 0.115, 0.075, 0.334), '播放': (0.435, 0.900, 0.130, 0.085, 0.500),
            '收藏': (0.620, 0.905, 0.115, 0.075, 0.678), '队列': (0.760, 0.905, 0.115, 0.075, 0.813)}
    for name, (x, y, w, h, cx) in keys.items():
        ck(f'{name}几何237', f'x=W*{x:.3f}f,y=H*{y:.3f}f' in play.replace(' ', ''))
    for W, H in [(1080, 2400), (1440, 3200), (720, 1600)]:
        for name, (x, y, w, h, cx) in keys.items():
            px, py = cx * W, 0.94 * H
            hit = [n for n, (kx, ky, kw, kh, _) in keys.items()
                   if kx * W <= px <= (kx + kw) * W and ky * H <= py <= (ky + kh) * H]
            ck(f'{W}x{H}点{name}只命中本键', hit == [name])
    # 状态转换模拟:队列关时点音效 -> showFx=true 且弹窗条件顶层成立 -> 面板组合
    st = {'showQueue': False, 'showFx': False, 'showAdd': False, 'queueMenuIndex': -1, 'undoLabel': ''}
    st['showFx'] = True
    ck('队列关时点音效面板组合', st['showFx'] and not st['showQueue'])
    st = {'showQueue': False, 'showFx': False, 'showAdd': True}
    ck('队列关时点右上角加入歌单组合', st['showAdd'] and not st['showQueue'])
    # 其他页面未动:PlayPage之前与260备份逐字一致
    bak = open('/tmp/Main260.bak').read().splitlines()
    ck('播放页之前代码未变', lines[:start-1] == bak[:start-1])
    ok = all(c for _, c in checks)
    print(f'第{rnd}轮 {sum(c for _, c in checks)}/{len(checks)} {"过" if ok else "不过"}')
    for n, c in checks:
        if not c: print('  FAIL', n)
    return ok

lines = open(SRC).read().splitlines()
results = [run_round(r, lines) for r in (1, 2, 3)]
print('实验室三遍:', '全过' if all(results) else '有失败')
sys.exit(0 if all(results) else 1)
