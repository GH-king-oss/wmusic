#!/usr/bin/env python3
"""0.3.315 实验室:提示音频拦截+组队时长门+错键,三遍模拟。
判定公式与 Core.kt NoticeGuard/QueueGate 逐字对齐(改公式须同步改这里)。
模拟操作:提示样本特征/正常短歌不误杀/换线路同平台/换平台同首/全败切下一首/
组队过滤/种子数据实测/错键。"""
import json, random, pathlib, sys
ROOT = pathlib.Path(__file__).resolve().parent.parent

def is_notice(url, final, total, br_kbps, meta):
    if total <= 0: return False
    if ("/lx/resource/" in url or "/lx/resource/" in final) and total < 600_000: return True
    if meta >= 45 and total < 500_000 and total < meta * 2500: return True
    est = total * 8 // (br_kbps * 1000) if br_kbps > 0 else -1
    if 1 <= est <= 40 and meta >= 90 and est * 100 < meta * 35 and total < 800_000: return True
    if meta <= 0 and total < 100_000 and 1 <= est <= 40: return True
    return False

SHORT_OK = {"儿歌亲子","助眠","ASMR/音效素材","播客/有声内容","白噪音/环境音",
            "胎教/孕产","戏曲/传统曲艺","深夜电台","冥想/瑜伽/正念"}
def too_short(dur, cat="", source="kw"):
    if source == "dt" or dur <= 0: return False
    return dur < (20 if cat in SHORT_OK else 45)

def mp3_bitrate(b):
    """与 Core.kt mp3BitrateKbps 同算法,喂合成帧验证。"""
    n = len(b); i = 0
    if n > 10 and b[:3] == b"ID3":
        sz = ((b[6]&0x7f)<<21)|((b[7]&0x7f)<<14)|((b[8]&0x7f)<<7)|(b[9]&0x7f)
        i = 10 + sz + (10 if b[5] & 0x10 else 0)
    brV1=[0,32,40,48,56,64,80,96,112,128,160,192,224,256,320]
    brV2=[0,8,16,24,32,40,48,56,64,80,96,112,128,144,160]
    srV1=[44100,48000,32000]; srV2=[22050,24000,16000]; srV25=[11025,12000,8000]
    frames=weighted=byt=guard=0
    while i+4 <= n and guard < 64:
        guard += 1
        h0,h1 = b[i], b[i+1]
        if h0 != 0xff or (h1 & 0xe0) != 0xe0: i += 1; continue
        ver=(h1>>3)&3; layer=(h1>>1)&3
        if ver == 1 or layer != 1: i += 1; continue
        h2=b[i+2]; br_idx=(h2>>4)&0xf; sr_idx=(h2>>2)&3; pad=(h2>>1)&1
        if br_idx in (0,15) or sr_idx == 3: i += 1; continue
        br = brV1[br_idx] if ver==3 else brV2[br_idx]
        sr = {3:srV1,2:srV2}.get(ver,srV25)[sr_idx]
        flen = (144 if ver==3 else 72)*br*1000//sr + pad
        if flen < 24: i += 1; continue
        frames += 1; weighted += br*flen; byt += flen; i += flen
    return weighted//byt if frames >= 2 and byt else 0

def synth_mp3_head(br_kbps=128, sr_idx=0, frames=24, id3=0):
    brV1=[0,32,40,48,56,64,80,96,112,128,160,192,224,256,320]
    idx = brV1.index(br_kbps); sr=[44100,48000,32000][sr_idx]
    flen = 144*br_kbps*1000//sr
    head = bytes([0xff,0xfb,(idx<<4)|(sr_idx<<2),0x00])
    body = (head + bytes(flen-4)) * frames
    if id3:
        tag = b"ID3\x03\x00\x00" + bytes([0,0,(id3>>7)&0x7f,id3&0x7f]) + bytes(id3)
        return tag + body
    return body

def resolve_sim(sources_by_platform, order, meta):
    """模拟 resolveUrl:同平台竞速换线路->跨平台同首->全败抛错切下一首。
    sources: [(name,url,total,br)] 返回 (结果,路径日志,冷却名单)"""
    log=[]; cooled=[]
    for plat in order:
        for name,url,total,br in sources_by_platform.get(plat,[]):
            if is_notice(url,url,total,br,meta):
                log.append(f"{plat}/{name}:提示音频屏蔽"); cooled.append((name,plat)); continue
            log.append(f"{plat}/{name}:出声"); return ("ok",plat,name),log,cooled
        log.append(f"{plat}:全线路失败")
    return None,log,cooled

fails=[]
def check(name,cond,detail=""):
    print(("PASS " if cond else "FAIL ")+name+(" "+detail if detail else ""))
    if not cond: fails.append(name)

for rnd in range(1,4):
    rng=random.Random(3150+rnd); print(f"--- 第{rnd}遍 ---")
    # 1 提示音频样本(用户特征:10几秒/约24秒,几十KB,元数据数分钟,部分/lx/resource/)
    samples=[
      ("24s/60KB/meta240", "https://cdn.kuwo.cn/x.mp3", 60_000, 20, 240),
      ("15s/45KB/meta200", "https://cdn.kuwo.cn/y.mp3", 45_000, 24, 200),
      ("24s/384KB@128k/meta180", "https://cdn.kuwo.cn/z.mp3", 384_000, 128, 180),
      ("lx/resource/80KB/meta180", "https://a.b/lx/resource/notice.mp3", 80_000, 32, 180),
      ("lx/resource无长度头续读尾80KB", "https://a.b/lx/resource/n2.mp3", 80_000, 0, 0),
      ("meta未知/70KB/估18s", "https://cdn/x.mp3", 70_000, 32, 0),
    ]
    for nm,url,total,br,meta in samples:
        check(f"提示拦截 {nm}", is_notice(url,url,total,br,meta))
    # 随机提示样本批量
    hit=0
    for _ in range(500):
        meta=rng.randint(120,360); dur=rng.choice([12,15,18,24,28])
        br=rng.choice([16,24,32,48,64,128]); total=dur*br*125
        hit+=is_notice("https://cdn/n.mp3","",total,br,meta)
    check("随机提示样本500拦截率", hit>=495, f"{hit}/500")
    # 2 正常歌不误杀:短歌/低码率/儿歌/VBR开头高码率/未知时长
    normals=[
      ("正常240s@128k",3_840_000,128,240),("正常240s@64k",1_920_000,64,240),
      ("短歌65s@128k",1_040_000,128,65),("短歌50s@64k",400_000,64,50),
      ("儿歌90s@96k",1_080_000,96,90),("45s@128k",720_000,128,45),
      ("VBR开头320k平均64k/240s",1_920_000,320,240),
      ("meta未知正常3MB",3_000_000,128,0),("探活未知体积",-1,0,240),
      ("90s@64k",720_000,64,90),("120s@96k",1_440_000,96,120),
    ]
    for nm,total,br,meta in normals:
        check(f"不误杀 {nm}", not is_notice("https://cdn/s.mp3","",total,br,meta))
    miss=0
    for _ in range(1000):
        meta=rng.randint(45,600); br=rng.choice([64,96,128,192,320])
        total=int(meta*br*125*rng.uniform(0.92,1.08))
        miss+=is_notice("https://cdn/s.mp3","",total,br,meta)
    check("随机正常歌1000误杀", miss==0, f"误杀{miss}")
    # MP3帧码率解析
    check("MP3头128k解析", mp3_bitrate(synth_mp3_head(128))==128)
    check("MP3头ID3+64k解析", mp3_bitrate(synth_mp3_head(64,id3=200))==64)
    check("非MP3回0", mp3_bitrate(bytes(4096))==0)
    # 3 换线路/换平台/切下一首 模拟操作
    notice=("源A","https://cdn/n.mp3",60_000,32); good=("源B","https://cdn/s.mp3",3_800_000,128)
    r,log,cool=resolve_sim({"kw":[notice,good]},["kw"],240)
    check("换线路同平台出声", r==("ok","kw","源B") and cool==[("源A","kw")], str(log))
    r,log,cool=resolve_sim({"kw":[notice,("源C","https://a/lx/resource/x.mp3",70_000,32)],
                            "wy":[good]},["kw","wy"],240)
    check("换平台同首出声", r==("ok","wy","源B"), str(log))
    r,log,cool=resolve_sim({"kw":[notice],"wy":[notice]},["kw","wy"],240)
    check("全败切下一首(抛错)", r is None and len(cool)==2, str(log))
    # 4 组队时长门
    check("组队拦5s/15s/44s", all(too_short(d) for d in (5,15,44)))
    check("组队放45s/60s/240s", not any(too_short(d) for d in (45,60,240)))
    check("组队未知时长放行", not too_short(0))
    check("特殊类拦15s放25s", too_short(15,"儿歌亲子") and not too_short(25,"儿歌亲子"))
    check("电台不拦", not too_short(10,"","dt"))
    queue=[{"dur":d} for d in (240,12,180,8,200,30,95)]
    kept=[q["dur"] for q in queue if not too_short(q["dur"])]
    check("组队队列过滤", kept==[240,180,200,95], str(kept))

# 5 种子数据实测+错键
cats=json.load(open(ROOT/"app/src/main/assets/first_tracks.json"))["cats"]
check("53类含「抖音」不含「抖音热歌」", "抖音" in cats and "抖音热歌" not in cats,
      f"cats={len(cats)} 抖音{len(cats.get('抖音',[]))}首")
src=(ROOT/"app/src/main/java/com/wmusic/app/MainActivity.kt").read_text()
check("错键已改", 'seedSongs(ctx,"抖音")' in src and 'seedSongs(ctx,"抖音热歌")' not in src)
short=[(c,s["duration"],s["name"]) for c,l in cats.items() for s in l
       if too_short(s.get("duration",0),c)]
check("种子636首过组队门", short==[], f"被拦{short}")
# 6 源码接线静态核查
lx=(ROOT/"app/src/main/java/com/wmusic/app/Lx.kt").read_text()
core=(ROOT/"app/src/main/java/com/wmusic/app/Core.kt").read_text()
speed=(ROOT/"app/src/main/java/com/wmusic/app/Speed.kt").read_text()
brain=(ROOT/"app/src/main/java/com/wmusic/app/Brain.kt").read_text()
check("解析探活判定接线", "NoticeGuard.isNotice" in lx and "提示音频已屏蔽" in lx)
check("提示记过期冷却kind2", 'm.contains("提示音频")->2' in lx)
check("换平台同首接线", "noticeSeen&&remain()>=1800" in lx and "findAlts" in lx)
check("不进缓存接线", speed.count("NoticeGuard.knownPath")>=3)
check("组队门decide接线", "QueueGate.tooShort" in brain)
check("版本0.3.315/615", '"0.3.315"' in (ROOT/"app/build.gradle.kts").read_text()
      and "versionCode = 615" in (ROOT/"app/build.gradle.kts").read_text())
for f in ("Core.kt","Lx.kt","Speed.kt","Brain.kt","GoldPool.kt","MainActivity.kt"):
    s=(ROOT/f"app/src/main/java/com/wmusic/app/{f}").read_text()
    check(f"{f}括号平衡", s.count("{")==s.count("}"), f"{s.count('{')}/{s.count('}')}")

print("RESULT", "ALL PASS" if not fails else f"FAIL {fails}")
sys.exit(1 if fails else 0)
