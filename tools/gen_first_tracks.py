#!/usr/bin/env python3
"""生成预置首曲索引 assets/first_tracks.json:53分类×12首真实歌曲(平台公开搜索接口实测)。
搜索词只用 GoldPool 每二级5金词中的锚点/风格词,不扩词。点击零搜索靠这份索引。"""
import json, re, time, urllib.request, urllib.parse
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
cats_src = (ROOT/'app/src/main/java/com/wmusic/app/Categories.kt').read_text()
gold_src = (ROOT/'app/src/main/java/com/wmusic/app/GoldPool.kt').read_text()

cats = []
for m in re.finditer(r'MusicCat\("([^"]+)",listOf\((.*?)\)\)', cats_src):
    subs = re.findall(r'SubCat\("([^"]+)","(P\d)"\)', m.group(2))
    cats.append((m.group(1), subs))
gold = {}
for m in re.finditer(r'"([^"|]+)\|([^"]+)" to listOf\(([^)]*)\)', gold_src):
    gold[(m.group(1), m.group(2))] = re.findall(r'"([^"]*)"', m.group(3))
alias = {"触发音/敲击": "场景ASMR", "转场卡点音效": "沉浸式ASMR", "环境道具音效": "角色扮演ASMR"}
def words(cat, sub):
    return gold.get((cat, sub)) or gold.get((cat, alias.get(sub, ''))) or [sub]

UA = {'User-Agent': 'Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36'}
def get(url, headers=None, timeout=8):
    req = urllib.request.Request(url, headers={**UA, **(headers or {})})
    return urllib.request.urlopen(req, timeout=timeout).read().decode('utf-8', 'ignore')
def enc(s): return urllib.parse.quote(s)

def search_kg(kw):
    j = json.loads(get(f"http://mobilecdn.kugou.com/api/v3/search/song?format=json&keyword={enc(kw)}&page=1&pagesize=30&showtype=1"))
    return [dict(id=o.get('hash',''), name=o.get('songname',''), singer=o.get('singername',''),
                 album=o.get('album_name',''), source='kg', duration=o.get('duration',0),
                 cover=(o.get('imgurl') or '').replace('{size}','400'),
                 qualities='128k,320k,flac', raw=str(o.get('album_id','')), publish=0)
            for o in j.get('data',{}).get('info',[]) if o.get('hash')]
def search_wy(kw):
    j = json.loads(get(f"https://music.163.com/api/search/get?s={enc(kw)}&type=1&offset=0&limit=30",
                       {'Referer':'https://music.163.com'}))
    out=[]
    for o in j.get('result',{}).get('songs',[]):
        ar = (o.get('artists') or [{}])[0]
        out.append(dict(id=str(o.get('id','')), name=o.get('name',''), singer=ar.get('name',''),
                        album=(o.get('album') or {}).get('name',''), source='wy',
                        duration=(o.get('duration',0) or 0)//1000,
                        cover=(o.get('album') or {}).get('picUrl',''),
                        qualities='128k,320k,flac', raw='', publish=(o.get('album') or {}).get('publishTime',0) or 0))
    return out
def search_tx(kw):
    url = ("https://c.y.qq.com/soso/fcgi-bin/client_search_cp?ct=24&qqmusic_ver=1298&new_json=1"
           "&remoteplace=txt.yqq.song&searchid=1&t=0&aggr=1&cr=1&catZhida=1&lossless=0&flag_qc=0"
           f"&p=1&n=30&w={enc(kw)}&g_tk=5381&loginUin=0&hostUin=0&format=json&inCharset=utf8"
           "&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0")
    j = json.loads(get(url, {'Referer':'https://y.qq.com'}))
    out=[]
    for o in j.get('data',{}).get('song',{}).get('list',[]):
        mid = o.get('mid','')
        if not mid: continue
        alb = (o.get('album') or {}).get('mid','')
        out.append(dict(id=mid, name=o.get('name',''),
                        singer=((o.get('singer') or [{}])[0]).get('name',''),
                        album=(o.get('album') or {}).get('name',''), source='tx',
                        duration=o.get('interval',0),
                        cover=f"https://y.gtimg.cn/music/photo_new/T002R300x300M000{alb}.jpg" if alb else '',
                        qualities='128k,320k,flac',
                        raw=json.dumps({"songmid":mid,"strMediaMid":(o.get('file') or {}).get('media_mid','')}),
                        publish=0))
    return out
def search_kw(kw):
    j = json.loads(get(f"http://search.kuwo.cn/r.s?client=kt&all={enc(kw)}&pn=0&rn=30&uid=794762570"
                       "&ver=kwplayer_ar_9.2.2.1&vipver=1&show_copyright_off=1&newver=1&ft=music"
                       "&cluster=0&strategy=2012&encoding=utf8&rformat=json&vermerge=1&mobi=1"))
    out=[]
    for o in j.get('abslist',[]):
        sid = (o.get('MUSICRID','') or '').replace('MUSIC_','')
        if not sid: continue
        out.append(dict(id=sid, name=o.get('SONGNAME') or o.get('NAME',''), singer=o.get('ARTIST',''),
                        album=o.get('ALBUM',''), source='kw',
                        duration=int(o['DURATION']) if str(o.get('DURATION','')).isdigit() else 0,
                        cover='', qualities='128k,320k,flac', raw='', publish=0))
    return out

SEARCHERS = [search_kg, search_wy, search_tx, search_kw]
LONG_OK = {"深夜电台","播客/有声内容","ASMR/音效素材","白噪音/环境音","助眠","冥想/瑜伽/正念","胎教/孕产","戏曲/传统曲艺","音乐视频"}
SCENE = re.compile(r'纯音乐|氛围|有声|工作室|歌单|BGM|背景音乐|专注|阅读|自习|暖场|合集|大全|铃声|伴奏|试听|片段')
def strict(cat, songs):
    dj_ok = cat in {"DJ/电音","抖音","动感健身","快乐时光","短视频二创形态"}
    kid_ok = cat == "儿歌亲子"; opera_ok = cat == "戏曲/传统曲艺"
    talk_ok = cat in {"深夜电台","播客/有声内容","搞笑/神曲/恶搞","助眠","冥想/瑜伽/正念","胎教/孕产"}
    out=[]
    for s in songs:
        t = s['name']+' '+s['singer']+' '+s['album']
        if not dj_ok and re.search(r'(?i)DJ|Remix|串烧|夜店|酒吧', t): continue
        if not kid_ok and cat != "胎教/孕产" and re.search(r'儿歌|宝宝|摇篮曲|胎教', t): continue
        if not opera_ok and re.search(r'京剧|豫剧|越剧|黄梅戏|评剧|秦腔', t): continue
        if not talk_ok and re.search(r'相声|小品|评书|有声书|故事会|电台节目|脱口秀', t): continue
        out.append(s)
    pos = {
        "欧美": lambda s: bool(re.search(r'[A-Za-z]{3,}', s['name']+' '+s['singer'])),
        "K-Pop/韩流": lambda s: bool(re.search(r'[가-힣]|[A-Za-z]{3,}', s['name']+' '+s['singer'])),
        "日系/日语": lambda s: bool(re.search(r'[぀-ヿ]|[A-Za-z]{3,}', s['name']+' '+s['singer'])),
        "儿歌亲子": lambda s: bool(re.search(r'儿歌|宝宝|儿童|亲子|动画|童谣|摇篮|早教', s['name']+s['album'])),
        "白噪音/环境音": lambda s: bool(re.search(r'雨|海浪|溪|森林|篝火|白噪音|环境|风扇|空调|城市|自然', s['name']+s['album'])),
        "ASMR/音效素材": lambda s: bool(re.search(r'(?i)ASMR|助眠|触发|敲击|耳语|音效', s['name']+s['album'])),
        "胎教/孕产": lambda s: bool(re.search(r'胎教|宝宝|婴儿|孕|莫扎特|安抚|自然', s['name']+s['album'])),
        "播客/有声内容": lambda s: bool(re.search(r'播客|有声|相声|评书|广播剧|谈话|故事', s['name']+s['album'])),
    }.get(cat)
    if pos:
        hit = [s for s in out if pos(s)]
        if len(hit) >= 8: return hit
    return out

def score(cat, s, rank):
    v = 100 - rank*2
    if s['cover']: v += 8
    if 90 <= s['duration'] <= 600: v += 10
    elif cat in LONG_OK and s['duration'] > 600: v += 4
    elif s['duration'] <= 0: v -= 6
    if SCENE.search(s['name']+' '+s['singer']): v -= 25
    if len(s['name']) > 18: v -= 8
    if not s['singer']: v -= 10
    return v

def fetch_cat(cat, subs):
    p0 = [n for n,p in subs if p == 'P0'] or [subs[0][0]]
    keys = []
    keys.append(words(cat, p0[0])[0])
    if len(words(cat, p0[0])) > 1: keys.append(words(cat, p0[0])[1])
    if len(p0) > 1: keys.append(words(cat, p0[1])[0])
    keys = list(dict.fromkeys(keys))
    scored = {}
    with ThreadPoolExecutor(max_workers=12) as ex:
        futs = {ex.submit(fn, k): k for k in keys for fn in SEARCHERS}
        for f in as_completed(futs):
            try: part = f.result()
            except Exception: continue
            for r, s in enumerate(strict(cat, part)):
                if not s['name'] or not s['id']: continue
                if cat not in LONG_OK and 1 <= s['duration'] <= 59: continue
                if cat not in LONG_OK and s['duration'] > 900: continue
                if re.search(r'试听|片段|铃声', s['name']): continue
                k = (s['source'], s['id'])
                v = score(cat, s, r)
                if k not in scored or v > scored[k][0]: scored[k] = (v, s)
    ranked = sorted(scored.values(), key=lambda x: -x[0])
    # 来源轮询保多样:首曲+备选不同平台,任一平台慢/过期立刻切备选
    by_src = {}
    for v, s in ranked: by_src.setdefault(s['source'], []).append((v, s))
    picked, used_work, singer_n = [], set(), {}
    order = sorted(by_src, key=lambda src: -by_src[src][0][0])
    while len(picked) < 12:
        progressed = False
        for src in order:
            if len(picked) >= 12: break
            while by_src[src]:
                v, s = by_src[src].pop(0)
                w = (re.sub(r'[^\w]','',s['name'].lower()), s['singer'].lower())
                if w in used_work: continue
                if singer_n.get(s['singer'],0) >= 2: continue
                used_work.add(w); singer_n[s['singer']] = singer_n.get(s['singer'],0)+1
                picked.append(s); progressed = True; break
        if not progressed: break
    return keys, picked

def main():
    t0 = time.time()
    result = {}
    with ThreadPoolExecutor(max_workers=8) as ex:
        futs = {ex.submit(fetch_cat, cat, subs): cat for cat, subs in cats}
        for f in as_completed(futs):
            cat = futs[f]
            try:
                keys, picked = f.result()
            except Exception as e:
                print(cat, 'FAIL', e); keys, picked = [], []
            result[cat] = picked
            print(f"{cat}: {len(picked)}首 keys={keys} src={[s['source'] for s in picked]} "
                  f"first={picked[0]['name'] if picked else '-'}")
    out = {"version": 1, "generated": int(time.time()),
           "cats": {cat: result.get(cat, []) for cat, _ in cats}}
    p = ROOT/'app/src/main/assets/first_tracks.json'
    p.write_text(json.dumps(out, ensure_ascii=False, separators=(',',':')))
    total = sum(len(v) for v in result.values())
    print(f"TOTAL cats={len(result)} songs={total} bytes={p.stat().st_size} "
          f"empty={[c for c,v in result.items() if not v]} thin={[c for c,v in result.items() if 0<len(v)<6]} "
          f"elapsed={time.time()-t0:.1f}s")

if __name__ == '__main__':
    main()
