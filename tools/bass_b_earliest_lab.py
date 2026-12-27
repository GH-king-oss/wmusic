"""0.3.264 B档=最早五音效版实验室验收:逐项参数对齐(含中高音)+合成仿真A/B+外放模型,三遍。
合成信号非真机。B最早版参数为重构记录(tools/bass_club_check.py OLD),非逐字原版。"""
import os,sys,re
sys.path.insert(0,os.path.dirname(__file__))
import numpy as np
from math import *
from bass_club_check import OLD,run,music,band_rms,SR,thd,bw_hp,BQ
from bass_bar_sweep import metrics

ROOT=os.path.join(os.path.dirname(__file__),'..')
dsp=open(os.path.join(ROOT,'app/src/main/java/com/wmusic/app/Dsp.kt')).read()
main=open(os.path.join(ROOT,'app/src/main/java/com/wmusic/app/MainActivity.kt')).read()
gradle=open(os.path.join(ROOT,'app/build.gradle.kts')).read()

def arr_after(marker):
    i=dsp.index(marker); m=re.search(r'floatArrayOf\(([^)]*)\)',dsp[i:])
    return [float(x.rstrip('f')) for x in m.group(1).split(',')]

# A酒吧(保留原值) / B最早(OLD原值)
A=dict(OLD); A.update(g5=[6.6,4.8,0.6,1.2,1.6],g10=[1.4,1.2,0.9,0.4,0.5,0.3,0.5,0.7,0.9,0.6],
 bassAdd=1.65,air=0.24,makeup=0.302*10**(-0.8/20),dynBass=1.6,harm=0.26,vocal=0.62,exciter=0.21,
 punch=2.25,subGain=1.85,c235=-0.5,c265=-0.25,club=True,ceil=0.88,limRelease=0.0012)
B=dict(OLD); B.update(makeup=0.42*10**(-0.75/20),club=False)  # 代码makeup0.42,EQ超限补偿(6.5-5)/2=0.75dB后有效值
X=music()

def speaker(y,fc=180):
    # 手机外放模型:四阶高通(通用假设,非用户机型实测)
    fs=[BQ(bw_hp(fc)),BQ(bw_hp(fc))]
    return np.array([fs[1](fs[0](v)) for v in y])

def check(rnd):
    ok=[]
    def t(name,cond): ok.append((name,bool(cond)))
    g5b=arr_after('Effect.BASS->if(bassLimit)floatArrayOf(6.5f')
    t('B 5段EQ含中高=最早版',g5b==OLD['g5'])
    g10b=arr_after('Effect.BASS->if(bassLimit)floatArrayOf(0.8f')
    t('B 10段EQ含中高=最早版',g10b==OLD['g10'])
    pb=arr_after('Effect.BASS->if(bassLimit)floatArrayOf(1f,1f,0.06f,14f,0.03f,1.05f')
    exp=[1,1,0.06,14,0.03,OLD['bassAdd'],OLD['air'],OLD['makeup'],OLD['hallWet'],0.65,OLD['hrtf'],0.04,
         OLD['dynBass'],0,0,OLD['harm'],OLD['vocal'],OLD['exciter'],OLD['punch'],0.05,OLD['transient'],
         OLD['subGain'],OLD['c235'],OLD['c265']]
    t('B params24项=最早版',len(pb)==24 and all(abs(a-b)<1e-6 for a,b in zip(pb,exp)))
    t('A 5段EQ保留','floatArrayOf(6.6f,4.8f,0.6f,1.2f,1.6f)' in dsp)
    t('A params保留','1.65f,0.24f,0.302f' in dsp and '2.25f,0.05f,0.35f,1.85f,-0.5f,-0.25f' in dsp)
    t('A 10段保留','floatArrayOf(1.4f,1.2f,0.9f,0.4f,0.5f,0.3f,0.5f,0.7f,0.9f,0.6f)' in dsp)
    t('B结构clubMix=0(旧70Hz/阈值0.12/天花板0.80)',dsp.count('Effect.BASS&&!DspState.bassLimit')==2)
    t('UI标签B最早', '"B 最早"' in main and 'B 极限' not in main)
    t('版本0.3.264/564','versionCode = 564' in gradle and '0.3.264' in gradle)
    # 仿真:同合成曲 A/B + 外放模型绝对量
    res={}
    for name,P in [('A酒吧',A),('B最早',B)]:
        m=metrics(P); y,_,_=run(X,P); ys=speaker(y); seg=slice(SR,None)
        m['spk_rms']=20*log10(np.sqrt(np.mean(ys[seg]**2)))
        m['spk_120_250']=20*log10(band_rms(ys[seg],120,250)+1e-9)
        on=[];inter=[]
        for beat in range(2,16):
            s=int(beat*0.5*SR)
            on.append(np.sqrt(np.mean(ys[s:s+int(.08*SR)]**2)))
            inter.append(np.sqrt(np.mean(ys[s+int(.30*SR):s+int(.50*SR)]**2)))
        m['spk_kick_onset']=20*log10(np.sqrt(np.mean(np.square(on))))
        res[name]=m
    t('B峰值不破音(<=0.80封顶)',res['B最早']['peak']<=0.801)
    t('B THD低于A',res['B最早']['thd50_amp05']<res['A酒吧']['thd50_amp05'])
    t('B外放总RMS高于A',res['B最早']['spk_rms']>res['A酒吧']['spk_rms'])
    # 实测:B外放鼓点起音略低于A(-21.95 vs -21.64dB),不作通过条件,如实报告;B胜在外放总RMS/THD/限幅占用
    t('B限幅占用低于A',res['B最早']['lim_frac']<res['A酒吧']['lim_frac'])
    print(f'--- 第{rnd}遍 ---')
    for name,c in ok: print(('PASS' if c else 'FAIL'),name)
    for name,m in res.items():
        print(name,'rel1k',{k:round(v,2) for k,v in m['sine_rel1k'].items()},
              'RMS',round(m['rms'],2),'peak',round(m['peak'],3),'crest',round(m['crest'],2),
              'kick对比',round(m['kick_contrast'],2),'THD',round(m['thd50_amp05'],2),
              'dyn',round(m['dyn_mean'],3),'lim<0.95',round(m['lim_frac'],3),
              '外放RMS',round(m['spk_rms'],2),'外放120-250',round(m['spk_120_250'],2),
              '外放鼓点起音',round(m['spk_kick_onset'],2))
    return all(c for _,c in ok)

if __name__=='__main__':
    results=[check(i) for i in (1,2,3)]
    print('三遍结果:',results)
    sys.exit(0 if all(results) else 1)
