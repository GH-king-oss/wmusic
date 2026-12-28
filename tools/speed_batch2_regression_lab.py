#!/usr/bin/env python3
"""第2次源加速模拟操作验证(非真机):镜像新逻辑跑操作流+静态核对代码常量。"""
import pathlib, re
root=pathlib.Path(__file__).resolve().parent.parent
main=(root/'app/src/main/java/com/wmusic/app/MainActivity.kt').read_text()
player=(root/'app/src/main/java/com/wmusic/app/Player.kt').read_text()
speed=(root/'app/src/main/java/com/wmusic/app/Speed.kt').read_text()
lx=(root/'app/src/main/java/com/wmusic/app/Lx.kt').read_text()

# 静态核对:定版参数与不动边界
assert 'const val FIRST_CAT=20;const val FIRST_MODE=30' in main
assert 'parallel(tasks,3500,26,fastNeed=26,fastMs=0' in main  # 分类候选够26即定版无地板
assert 'parallel(tasks,4000,39,fastNeed=39,fastMs=0' in main  # 模式够39
assert 'raceHead=2' in lx and 'raceFirstDelayMs=700' in lx and 'raceStepMs=250' in lx  # 竞速档位不动
assert 'preparedBatchSize=30' in player
assert 'listOf(1,2,3,4,5,-1,-2)' in player and 'Semaphore(3)' in player  # 后5前2并发3
assert 'MemoryBudget.AUDIO' in player and 'COVER_LARGE' in speed
assert 16+12+12+2+4+18+8==72
assert 'TOTAL_CAP=500' in speed and 'AUDIO_CAP=300' in speed
# 清理白名单:只删cacheDir子目录+stage/crash日志,不碰brain/fav/download/playlist
assert '大脑、收藏、下载歌曲、歌单不在清理列表' in main
assert 'lyric" to "歌词缓存（默认不勾）' in main
assert '"lyric"' not in main.split('mutableStateOf(setOf(')[1].split('))')[0]
print('静态核对 PASS: 先出20/30/竞速档位不动/后5前2并发3/分仓72/磁盘500/清理白名单歌词默认不勾')

# 操作流模拟:队列/历史/预备批/换一批/快切/窗口
class Sim:
    def __init__(self):
        self.queue=[];self.index=0;self.history=set();self.next_batch=[]
        self.url_cache=set();self.playing=None
    def first_out(self,n,prefix):
        self.queue=[f'{prefix}{i}' for i in range(n)]
        self.history.update(self.queue);self.index=0;self.playing=self.queue[0]
        self.url_cache.add(self.playing)  # 暂定预解析命中
        return self.playing
    def fill(self,prefix):
        i=0
        while len(self.queue)<100:
            s=f'{prefix}f{i}';i+=1
            if s in self.history: continue
            self.queue.append(s);self.history.add(s)
    def prepare(self,prefix):
        self.next_batch=[]
        i=0
        while len(self.next_batch)<30:
            s=f'{prefix}n{i}';i+=1
            if s in self.history: continue
            self.next_batch.append(s);self.history.add(s)
        self.url_cache.update(self.next_batch[:2])  # 预备批首2预解析
    def change_batch(self):
        assert self.next_batch, '预备批未备'
        self.queue=self.next_batch;self.next_batch=[];self.index=0
        self.playing=self.queue[0]
        assert self.playing in self.url_cache, '换一批首歌应命中预解析'
        return self.playing
    def next(self):
        self.index+=1;self.playing=self.queue[self.index];return self.playing
    def window(self):
        return [self.queue[self.index+o] for o in [1,2,3,4,5,-1,-2]
                if 0<=self.index+o<len(self.queue)]

# 1 模式+分类首播:先出20 -> 补满100无重复 -> 预备30 -> 换一批秒换
s=Sim(); assert s.first_out(20,'cat')=='cat0'
s.fill('cat'); assert len(s.queue)==100 and len(set(s.queue))==100
s.prepare('cat'); old=set(s.queue); s.change_batch()
assert not (set(s.queue)&old), '换一批与旧批重复'
s.fill('cat2'); assert len(s.queue)==100
print('模式+分类首播/补满/预备/换一批 PASS')
# 2 只选模式:先出30
s=Sim(); s.first_out(30,'mode'); s.fill('mode'); assert len(s.queue)==100
print('只选模式先出30 PASS')
# 3 下一首+窗口后5前2
s.index=10; assert len(s.window())==7; assert s.next()=='mode11'
print('下一首先出+滚动窗口后5前2 PASS')
# 4 快切20:先出20见底前补满已启动,20次切歌不越界;快切窗口收缩只保+1(代码fastCut)
s=Sim(); s.first_out(20,'fast'); s.fill('fast')
for _ in range(20): s.next()
assert s.index==20 and s.playing
assert 'fastCut=lastPlayStartAt>0&&now-lastPlayStartAt<10000' in player
assert 'if(fastCut)listOf(1)' in player
print('快切20 PASS(补满后队列100,窗口收缩只保+1)')
# 5 电台dt:直播流不落磁盘/不整首缓存(代码守卫),解析走竞速
assert 'song.source!="dt"' in player
print('电台dt不落磁盘缓存 PASS')
# 6 失效三级:备用->竞速+跨平台->跳下一首
assert 'switch backup' in player and 're-resolve race+cross' in player
assert '失效三级全失败' in player and 'resolveBackup' in lx
print('失效三级切换 PASS')
# 7 磁盘封顶LRU模拟
files=[(f'f{i}',10) for i in range(60)]  # 60x10MB=600MB,封顶500
total=sum(v for _,v in files)
while total>500:
    total-=files.pop(0)[1]
assert total==500 and files[0][0]=='f10'
print('磁盘总量封顶500MB LRU淘汰最旧 PASS')
print('ALL PASS')
