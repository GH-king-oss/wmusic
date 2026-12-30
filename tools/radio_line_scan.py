#!/usr/bin/env python3
"""扫电台全部线路:只报确认404/410死线(超时/403地域限制不算死,不误删)。"""
import json, re, urllib.request, urllib.error
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path
ROOT = Path(__file__).resolve().parent.parent
text = (ROOT/'app/src/main/assets/lx-radio.js').read_text()
start = text.index('var STATIONS'); arr_start = text.index('[', start)
arr_end = text.index('];', arr_start)
stations = json.loads(text[arr_start:arr_end+1])
jobs = []
for st in stations:
    for u in st.get('urls') or [st['url']]:
        jobs.append((st['name'], u))
import sys
shard=int(sys.argv[1]) if len(sys.argv)>1 else 0; nshard=int(sys.argv[2]) if len(sys.argv)>2 else 1
jobs=[j for i,j in enumerate(jobs) if i%nshard==shard]
print(f"stations={len(stations)} shard={shard}/{nshard} lines={len(jobs)}")

def probe(job):
    name, u = job
    try:
        req = urllib.request.Request(u, headers={'User-Agent':'Lavf/60.16.100','Range':'bytes=0-1023'})
        r = urllib.request.urlopen(req, timeout=5)
        r.read(1024); return name, u, r.status
    except urllib.error.HTTPError as e:
        return name, u, e.code
    except Exception as e:
        return name, u, type(e).__name__

dead, other = [], {}
with ThreadPoolExecutor(max_workers=32) as ex:
    for f in as_completed([ex.submit(probe, j) for j in jobs]):
        name, u, code = f.result()
        if code in (404, 410): dead.append((name, u, code))
        elif code not in (200, 206): other.setdefault(str(code), []).append((name, u))
for name, u, code in sorted(dead): print(f"DEAD {code} {name} {u}")
for code, lst in sorted(other.items()): print(f"OTHER {code} count={len(lst)} e.g. {lst[:3]}")
print(f"dead={len(dead)}")
Path(f'/tmp/radio_dead_{shard}.json').write_text(json.dumps(dead, ensure_ascii=False))
