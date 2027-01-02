#!/usr/bin/env python3
"""0.3.316 至臻母带 + 电台删除保护实验室(本机合成信号,非真机)。

口径:
- 状态机/电台场景:按 Kotlin 逻辑建模模拟,含旧逻辑对照(旧版应失败)。
- 音频:确定性合成信号(鼓点/贝斯/人声谐波/伴奏 Side/高频)过简化链模型,
  参数从 Dsp.kt/Player.kt 源码解析,不在实验室另抄一份增量表。
  简化处:后环绕去相关/HRIR、殿堂/IR 卷积、限幅攻放用近似;EQ/分频/
  动态/胶水/软削按源码公式。净效果数据只代表本模型,真机同歌同音量为准。
- 不罗列完整参数表,只报净效果(RMS/低频/临场/真峰值)与方向比值区间。
"""
import math
import re
import sys
from pathlib import Path

import numpy as np
from scipy import signal as sig
from scipy.ndimage import maximum_filter1d

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "app/src/main/java/com/wmusic/app"
SR = 44100
fails = []
notes = []


def check(name, ok, detail=""):
    print(("PASS " if ok else "FAIL ") + name + (f"  {detail}" if detail else ""))
    if not ok:
        fails.append(name)


# ---------- 源码解析(参数以源码为准) ----------
dsp = (SRC / "Dsp.kt").read_text()
player = (SRC / "Player.kt").read_text()
lx = (SRC / "Lx.kt").read_text()
speed = (SRC / "Speed.kt").read_text()
main = (SRC / "MainActivity.kt").read_text()


def arr_after(text, name):
    m = re.search(name + r"\s*=\s*(?:if\(masterOn\))?floatArrayOf\(([^)]*)\)", text)
    return [float(x.rstrip("f")) for x in m.group(1).split(",") if x.strip()]


INC5 = arr_after(dsp, "masterInc5")
INC10 = arr_after(dsp, "masterInc10")
TARGET = arr_after(dsp, "masterTarget")
FB_INC = arr_after(player, "masterInc")
MAKEUP_BASS, MAKEUP_OTHER = [float(x) for x in re.search(
    r"p\[7\]\*=if\(effect==Effect\.BASS\)([\d.]+)f else ([\d.]+)f", dsp).groups()]
PRES_SCALE = float(re.search(r"presScale=if\(effect==Effect\.VOCAL\)([\d.]+)f", dsp).group(1))
SPATIAL_FRAC = float(re.search(r"\(masterTarget\[i\]-p\[i\]\)\*([\d.]+)f", dsp).group(1))
CEIL_ADD = float(re.search(r"0\.80f\+([\d.]+)f\*masterMix", dsp).group(1))
GLUE_ADD = float(re.search(r"glue=1f\+([\d.]+)f\*masterMix", dsp).group(1))

# 基底 gains(5)/gains10(10)/params(24) 按数组长度分类解析;BASS 两档
BASE = {}
for m in re.finditer(r"Effect\.(\w+)->(.*?)(?=\n\s*Effect\.|\n\s*\}|\n fun |\n val bypass)",
                     dsp, re.S):
    eff, seg = m.group(1), m.group(2)
    for a in re.finditer(r"floatArrayOf\(([^)]*)\)", seg):
        vals = [float(x.rstrip("f")) for x in a.group(1).split(",") if x.strip()]
        kind = {5: "g5", 10: "g10", 24: "p"}.get(len(vals))
        if not kind:
            continue
        if eff == "BASS":
            # 段内先 B 档(bassLimit)后 A 档
            key = "BASS_B" if f"BASS_B_{kind}" not in BASE else "BASS_A"
            BASE[f"{key}_{kind}"] = vals
        else:
            BASE.setdefault(f"{eff}_{kind}", vals)
BASE["BLACK_DIAMOND_p"] = TARGET[:]
BASE.setdefault("NONE_g10", [0.0] * 10)  # 源码 FloatArray(10) 零增益
BASES = ["NONE", "HIFI", "VOCAL", "PANORAMA_51", "LIVE", "BASS_A", "BASS_B"]


def base_of(base):
    return "BASS" if base.startswith("BASS") else base


def gains(base, master):
    g5 = BASE[f"{base}_g5"][:]
    g10 = BASE[f"{base}_g10"][:]
    if master:
        ps = PRES_SCALE if base == "VOCAL" else 1.0
        g5 = [min(12.0, max(-12.0, g5[i] + INC5[i] * (ps if i in (2, 3) else 1.0)))
              for i in range(5)]
        g10 = [g10[i] + INC10[i] * (ps if i in (5, 6, 7) else 1.0) for i in range(10)]
    return g5, g10


def params(base, master):
    p = BASE[f"{base}_p"][:]
    if not master:
        # 耳机余量:无耳机时基底 excess(与源码同公式)
        excess = max(0.0, max(BASE[f"{base}_g5"]) - 5.0)
        if excess > 0:
            p[7] *= 10 ** (-excess * 0.5 / 20)
        return p
    bass_core = base_of(base) == "BASS"
    for i in range(24):
        if i in (3, 7):
            continue
        if bass_core and i in (5, 12, 18, 21, 22, 23):
            continue
        if i in (22, 23):
            p[i] = min(p[i], TARGET[i])
        elif TARGET[i] > p[i]:
            p[i] = p[i] + (TARGET[i] - p[i]) * SPATIAL_FRAC
    p[7] *= MAKEUP_BASS if bass_core else MAKEUP_OTHER
    excess = max(0.0, max(BASE[f"{base}_g5"]) - 5.0)
    if excess > 0:
        p[7] *= 10 ** (-excess * 0.5 / 20)
    return p


# ---------- 合成信号 ----------
def synth(seed):
    rng = np.random.default_rng(seed)
    n = SR * 4
    t = np.arange(n) / SR
    f0 = [196.0, 220.0, 247.0][seed % 3]
    beat = [0.50, 0.46, 0.54][seed % 3]
    mid = np.zeros(n)
    # 人声谐波(临场带能量主体),带呼吸包络
    env = 0.75 + 0.25 * np.sin(2 * np.pi * 0.7 * t + seed)
    for k, a in [(1, .30), (2, .20), (3, .13), (5, .09), (8, .06), (12, .04), (16, .025)]:
        mid += a * np.sin(2 * np.pi * f0 * k * t + 0.3 * k) * env
    # 贝斯线
    bass_notes = [55.0, 65.4, 49.0, 73.4]
    for i in range(8):
        s = int(i * beat * SR); e = min(n, s + int(beat * SR))
        seg = np.arange(e - s) / SR
        mid[s:e] += 0.34 * np.sin(2 * np.pi * bass_notes[i % 4] * seg) * np.exp(-seg * 3)
    # 鼓点 kick
    for i in range(8):
        s = int(i * beat * SR); e = min(n, s + int(0.18 * SR))
        seg = np.arange(e - s) / SR
        mid[s:e] += 0.62 * np.sin(2 * np.pi * (58 - 18 * seg / 0.18) * seg) * np.exp(-seg * 16)
    # 伴奏 Side(左右反相成分) + 高频帽子
    side = 0.13 * np.sin(2 * np.pi * f0 * 2.5 * t) + 0.09 * np.sin(2 * np.pi * f0 * 3.75 * t + 1.0)
    hat = np.zeros(n)
    noise = rng.standard_normal(n)
    hp = noise - np.convolve(noise, np.ones(8) / 8, mode="same")
    for i in range(16):
        s = int(i * beat / 2 * SR); e = min(n, s + int(0.05 * SR))
        hat[s:e] += hp[s:e] * 0.16 * np.exp(-np.arange(e - s) / SR * 90)
    left = mid + side + hat
    right = mid - side + hat * 0.85
    peak = max(np.max(np.abs(left)), np.max(np.abs(right)))
    return left / peak * 0.89, right / peak * 0.89


# ---------- DSP 简化链 ----------
def lp(x, fc):
    a = 1 - math.exp(-2 * math.pi * fc / SR)
    return sig.lfilter([a], [1, -(1 - a)], x)


def delay(x, ms):
    d = max(1, int(SR * ms / 1000))
    return np.concatenate([np.zeros(d), x[:-d]])


def biquad_coeff(f, g_db, q, kind="peak"):
    f = min(f, SR * 0.45)
    a = 10 ** (g_db / 40)
    w = 2 * math.pi * f / SR
    cw, sw = math.cos(w), math.sin(w)
    if kind == "peak":
        alpha = sw / (2 * q)
        b = [1 + alpha * a, -2 * cw, 1 - alpha * a]
        aa = [1 + alpha / a, -2 * cw, 1 - alpha / a]
    else:  # shelf S=1, 与源码 updateCoeff 同式
        alpha = sw / 2 * math.sqrt(2)
        sq = 2 * math.sqrt(a) * alpha
        if kind == "low":
            b = [a * ((a + 1) - (a - 1) * cw + sq), 2 * a * ((a - 1) - (a + 1) * cw),
                 a * ((a + 1) - (a - 1) * cw - sq)]
            aa = [(a + 1) + (a - 1) * cw + sq, -2 * ((a - 1) + (a + 1) * cw),
                  (a + 1) + (a - 1) * cw - sq]
        else:
            b = [a * ((a + 1) + (a - 1) * cw + sq), -2 * a * ((a - 1) + (a + 1) * cw),
                 a * ((a + 1) + (a - 1) * cw - sq)]
            aa = [(a + 1) - (a - 1) * cw + sq, 2 * ((a - 1) - (a + 1) * cw),
                  (a + 1) - (a - 1) * cw - sq]
    return np.array(b) / aa[0], np.array(aa) / aa[0]


def butter(f, kind):
    w = 2 * math.pi * min(f, SR * 0.45) / SR
    alpha = math.sin(w) / (2 * 0.70710678)
    cw = math.cos(w)
    if kind == "low":
        b = [(1 - cw) / 2, 1 - cw, (1 - cw) / 2]
    else:
        b = [(1 + cw) / 2, -(1 + cw), (1 + cw) / 2]
    aa = [1 + alpha, -2 * cw, 1 - alpha]
    return np.array(b) / aa[0], np.array(aa) / aa[0]


def run_biquad(x, coeff):
    b, a = coeff
    return sig.lfilter(b, a, x)


def process(left, right, base, master):
    if base == "NONE" and not master:
        return left.copy(), right.copy()  # 真直通 bypass
    p = params(base, master)
    g5, g10 = gains(base, master)
    (center, side_gain, rear, rear_ms, refl, bass_add, air_add, makeup, hall_wet,
     hall_fb, hrtf, ir_wet, dyn_bass, deess, rear_mid, harm_g, vocal_f, exciter,
     punch, decor, transient, sub_gain, c235, c265) = p
    club = 1.0 if base == "BASS_A" else 0.0
    if club:
        b, a = butter(25, "high")
        l = sig.lfilter(b, a, left); r = sig.lfilter(b, a, right)
    else:
        l = left - lp(left, 22); r = right - lp(right, 22)
    mid = (l + r) / 2; side = (l - r) / 2
    side_lp = lp(side, 7000)
    rear_sig = delay(side_lp, rear_ms)
    rear_mid_sig = delay(lp(mid, 2500), rear_ms)
    refl_l, refl_r = lp(l, 4000), lp(r, 4000)
    refl_from_r = (-0.55 * delay(refl_r, 11) + 0.38 * delay(refl_r, 23)
                   - 0.24 * delay(refl_r, 37))
    refl_from_l = (0.55 * delay(refl_l, 7) - 0.38 * delay(refl_l, 17)
                   + 0.24 * delay(refl_l, 29))
    bass_lp = lp(mid, 120)
    bass_env = lp(np.abs(bass_lp), 8)
    if dyn_bass > 0:
        bass_dyn = 1 / (1 + dyn_bass * np.maximum(0, bass_env - 0.12) / 0.12)
    else:
        bass_dyn = np.ones_like(mid)
    cross_l = delay(refl_r, 0.35); cross_r = delay(refl_l, 0.35)
    side_low = lp(side, 180)
    ratio = np.mean(np.abs(side)) / (np.mean(np.abs(mid)) + 1e-4)
    adapt = min(1.12, max(0.78, 1.12 - 0.45 * max(0.0, ratio - 0.35))) \
        if side_gain > 1.1 else 1.0
    eff_side = min(side_gain, 0.90) * side_low + side_gain * adapt * (side - side_low)
    sat = 0.5 * (np.tanh(1.1 * (np.roll(bass_lp, 1) + bass_lp)) + np.tanh(2.2 * bass_lp))
    harm = harm_g * lp(sat - lp(sat, 110), 650)
    pres = lp(mid, 3600) - lp(mid, 700)
    air_res = mid - lp(mid, 7000)
    bass_fast = lp(np.abs(bass_lp), 60)
    hp_mid = mid - lp(mid, 2500)
    trans = transient * np.minimum(
        1.2, np.maximum(0, lp(np.abs(hp_mid), 80) - lp(np.abs(hp_mid), 8))
        / (lp(np.abs(hp_mid), 8) + 0.02)) * hp_mid
    sub_sig = sub_gain * bass_dyn * lp(mid, 70) * (1 - club)
    extra = (vocal_f * pres + exciter * 0.5 * (
        np.tanh(1.25 * (np.roll(air_res, 1) + air_res)) + np.tanh(2.5 * air_res))
        + punch * np.maximum(0, bass_fast - bass_env) * np.sign(bass_lp) + trans)
    rear_l, rear_r = rear_sig, -rear_sig  # 去相关/HRIR 近似省略
    out_l = (center * mid + eff_side + rear * (rear_l + rear_mid * rear_mid_sig)
             + refl * refl_from_r + bass_add * bass_dyn * bass_lp + hrtf * cross_l
             + harm + extra + sub_sig)
    out_r = (center * mid - eff_side + rear * (rear_r + rear_mid * rear_mid_sig)
             + refl * refl_from_l + bass_add * bass_dyn * bass_lp + hrtf * cross_r
             + harm + extra + sub_sig)
    out_l = out_l + air_add * (out_l - lp(out_l, 7000))
    out_r = out_r + air_add * (out_r - lp(out_r, 7000))
    if hall_wet > 0:  # 殿堂近似:延迟低通湿声
        out_l = out_l + hall_wet * delay(lp(out_l, 3000), 31)
        out_r = out_r + hall_wet * delay(lp(out_r, 3000), 33)
    if ir_wet > 0:  # IR 近似
        out_l = out_l + ir_wet * 0.5 * delay(lp(out_l, 5000), 12)
        out_r = out_r + ir_wet * 0.5 * delay(lp(out_r, 5000), 12)
    if club:  # 100Hz LR4 互补分频
        bl, al = butter(100, "low"); bh, ah = butter(100, "high")
        def lr4(x, b, a):
            return sig.lfilter(b, a, sig.lfilter(b, a, x))
        lp_l, lp_r = lr4(out_l, bl, al), lr4(out_r, bl, al)
        hp_l, hp_r = lr4(out_l, bh, ah), lr4(out_r, bh, ah)
        club_env = lp(np.abs((lp_l + lp_r) / 2), 4)
        dyn_club = 1 / (1 + dyn_bass * np.maximum(0, club_env - 0.26) / 0.26)
        boost = 1 + (sub_gain - 1) * dyn_club
        out_l, out_r = hp_l + boost * lp_l, hp_r + boost * lp_r
    # EQ5 + EQ10 + 净空 + makeup
    freqs5 = [60, 230, 910, 3600, 14000]
    for ch in range(2):
        x = out_l if ch == 0 else out_r
        for i, f in enumerate(freqs5):
            kind = "low" if i == 0 else "high" if i == 4 else "peak"
            x = run_biquad(x, biquad_coeff(f, g5[i], 1.0, kind))
        for i, f in enumerate([31.25, 62.5, 125, 250, 500, 1000, 2000, 4000, 8000, 16000]):
            x = run_biquad(x, biquad_coeff(f, g10[i], 1.2))
        x = run_biquad(x, biquad_coeff(235, c235, 1.4))
        x = run_biquad(x, biquad_coeff(265, c265, 1.0))
        x = x * makeup
        if ch == 0:
            out_l = x
        else:
            out_r = x
    if deess > 0:
        band_l = lp(out_l, 8000) - lp(out_l, 4500)
        band_r = lp(out_r, 8000) - lp(out_r, 4500)
        env = lp(np.maximum(np.abs(band_l), np.abs(band_r)), 60)
        g = deess * np.clip((env - 0.015) / 0.03, 0, 1)
        out_l, out_r = out_l - g * band_l, out_r - g * band_r
    # 浑浊动态 + 三频段胶水(至臻加强)
    glue = 1 + GLUE_ADD if master else 1.0
    mud_l = lp(out_l, 400) - lp(out_l, 200)
    mud_r = lp(out_r, 400) - lp(out_r, 200)
    mud_env = lp(np.maximum(np.abs(mud_l), np.abs(mud_r)), 6)
    mud_g = 0.28 * (1 + 0.25 * (1 if master else 0)) * np.clip((mud_env - 0.03) / 0.05, 0, 1)
    out_l, out_r = out_l - mud_g * mud_l, out_r - mud_g * mud_r
    def bands(x):
        low = lp(x, 150); hi = x - lp(x, 6000)
        return low, x - low - hi, hi
    lo_l, mi_l, hi_l = bands(out_l)
    lo_r, mi_r, hi_r = bands(out_r)
    env_lo = lp(np.maximum(np.abs(lo_l), np.abs(lo_r)), 10)
    env_mi = lp(np.maximum(np.abs(mi_l), np.abs(mi_r)), 10)
    env_hi = lp(np.maximum(np.abs(hi_l), np.abs(hi_r)), 10)
    mb_thr = 0.18 + 0.14 * club
    mb_coef = (0.14 - 0.06 * club) * glue
    g_lo = 1 / (1 + mb_coef * np.maximum(0, env_lo - mb_thr) / mb_thr)
    g_mi = 1 / (1 + 0.10 * glue * np.maximum(0, env_mi - 0.16) / 0.16)
    g_hi = 1 / (1 + 0.12 * glue * np.maximum(0, env_hi - 0.06) / 0.06)
    out_l = lo_l * g_lo + mi_l * g_mi + hi_l * g_hi
    out_r = lo_r * g_lo + mi_r * g_mi + hi_r * g_hi
    # 前瞻限幅近似 + 软削
    ceiling = max(0.80 + CEIL_ADD * (1 if master else 0), 0.80 + 0.08 * club)
    pk = maximum_filter1d(np.maximum(np.abs(out_l), np.abs(out_r)), size=193, mode="nearest")
    target = np.minimum(1.0, ceiling / np.maximum(pk, 1e-6))
    gain = lp(target, 2.0)              # 释放平滑近似
    gain = np.minimum(gain, np.roll(target, -96))  # 前瞻攻近似
    gain[-96:] = np.minimum(gain[-96:], target[-96:])
    clip_mix = max(club, 0.4 * (1 if master else 0))
    knee, span = 0.71 + 0.09 * clip_mix, 0.09 + 0.01 * clip_mix
    def soft(x):
        a = np.abs(x)
        return np.where(a <= knee, x, np.sign(x) * (knee + span * np.tanh((a - knee) / span)))
    return soft(out_l * gain), soft(out_r * gain)


def metrics(left, right):
    rms = math.sqrt((np.mean(left ** 2) + np.mean(right ** 2)) / 2)
    def band(lo, hi):
        tot = 0.0
        for x in (left, right):
            spec = np.fft.rfft(x * np.hanning(len(x)))
            freqs = np.fft.rfftfreq(len(x), 1 / SR)
            m = (freqs >= lo) & (freqs < hi)
            tot += np.sum(np.abs(spec[m]) ** 2)
        return tot
    up_l = sig.resample_poly(left, 4, 1)
    up_r = sig.resample_poly(right, 4, 1)
    tp = max(np.max(np.abs(up_l)), np.max(np.abs(up_r)))
    # 频段口径:低频20-160Hz/临场2-5kHz(标准临场带)/人声带700-3600Hz另报
    return {"rms": rms, "low": band(20, 160), "pres": band(2000, 5000),
            "vocal": band(700, 3600),
            "air": band(8000, 16000), "mud": band(200, 400),
            "tp_db": 20 * math.log10(max(tp, 1e-9))}


def db_ratio(a, b):
    return 10 * math.log10(max(a, 1e-18) / max(b, 1e-18))


# ---------- 一、电台删除保护场景模拟 ----------
def radio_count(scripts, enabled_only):
    return sum(1 for s in scripts if s["radio"] and (s["enabled"] or not enabled_only))


def ensure_model(scripts, recorded, was_installed, new_logic):
    """返回 (剩余脚本名列表, 是否塞回内置)。scripts: dict(name,enabled,radio,user)"""
    scripts = [dict(s) for s in scripts]
    count = radio_count(scripts, enabled_only=not new_logic)
    has_imported = any(s["radio"] and s["enabled"] and s["user"] for s in scripts)
    user_radio = count >= 2 or (new_logic and has_imported)
    recorded_src = next((s for s in scripts if s["file"] == recorded), None)
    old_builtin = recorded_src or next(
        (s for s in scripts if s["name"] == "万律归宗完整电台"), None)
    if new_logic:
        do_import = recorded_src is not None or (
            not user_radio and (old_builtin is not None or not was_installed))
    else:
        do_import = old_builtin is not None or not was_installed
    revived = False
    if do_import:
        revived = True
        keep = []
        for s in scripts:
            if s["file"] == recorded or (
                    not user_radio and not recorded
                    and s["name"] == "万律归宗完整电台"):
                continue
            keep.append(s)
        keep.append({"name": "万律归宗完整电台", "enabled": True,
                     "radio": True, "user": False, "file": "new_builtin"})
        if old_builtin is not None and not old_builtin["enabled"]:
            keep[-1]["enabled"] = False
        scripts = keep
    return scripts, revived


def update_model(scripts, recorded, new_logic):
    scripts = [dict(s) for s in scripts]
    count = radio_count(scripts, enabled_only=not new_logic)
    has_imported = any(s["radio"] and s["enabled"] and s["user"] for s in scripts)
    if count >= 2 or (new_logic and has_imported):
        return scripts, False
    keep = [s for s in scripts if not (
        s["file"] == recorded or (not recorded and s["name"] == "万律归宗完整电台"))]
    keep.append({"name": "万律归宗完整电台", "enabled": True,
                 "radio": True, "user": False, "file": "new_builtin"})
    return keep, True


U = {"name": "万律归宗完整电台", "enabled": True, "radio": True, "user": True, "file": "user"}
B_OFF = {"name": "万律归宗完整电台", "enabled": False, "radio": True, "user": False, "file": "old_builtin"}
B_ON = dict(B_OFF, enabled=True)

for label, scripts in [("用户启用+内置停用", [U, B_OFF]),
                       ("用户启用+内置已删", [U])]:
    for fn, fname in [(lambda s, nl: ensure_model(s, "", True, nl), "升级"),
                      (lambda s, nl: update_model(s, "", nl), "手动更新")]:
        old, old_rev = fn(scripts, False)
        new, new_rev = fn(scripts, True)
        old_user = any(s["file"] == "user" for s in old)
        new_user = any(s["file"] == "user" for s in new)
        check(f"电台{fname}:{label} 旧逻辑对照(误删/复活)",
              not old_user and old_rev, f"旧:user在={old_user} 复活={old_rev}")
        check(f"电台{fname}:{label} 新逻辑用户台单在+内置不复活",
              new_user and not new_rev, f"新:user在={new_user} 复活={new_rev}")

# 回归:仅停用旧内置照常升级保留停用;记录在案+用户共存只换记录那份;首装;删内置无用户不塞回
s, rev = ensure_model([B_OFF], "", True, True)
check("电台回归:仅停用旧内置升级且保留停用",
      rev and len(s) == 1 and not s[0]["enabled"] and s[0]["file"] == "new_builtin")
s, rev = ensure_model([U, dict(B_ON, file="rec")], "rec", True, True)
check("电台回归:记录在案+用户共存只换记录份",
      rev and any(x["file"] == "user" for x in s)
      and not any(x["file"] == "rec" for x in s))
s, rev = ensure_model([], "", False, True)
check("电台回归:首装导入内置", rev and len(s) == 1 and s[0]["enabled"])
s, rev = ensure_model([], "", True, True)
check("电台回归:已删内置无用户不塞回", not rev and len(s) == 0)
check("源码:radioScriptCount数全部(无enabled过滤)",
      "filter{it.enabled}" not in speed.split("fun radioScriptCount")[1].split("fun stations")[0])
check("源码:importedScript仍只认启用",
      "filter{it.enabled}" in speed.split("fun importedScript")[1].split("fun hasImported")[0])
check("源码:ensure/update删除保护含hasImported",
      lx.count("RadioStations.hasImported(c)") >= 2)

# ---------- 二、至臻状态机模拟 ----------
class State:
    def __init__(self, new_logic=True):
        self.effect, self.master, self.store, self.new = "NONE", False, {}, new_logic
    def apply_master(self, on):
        if not self.new and on and self.effect == "NONE":
            self.master = False; self.store["masterOn"] = "0"; return False
        self.master = on; self.store["masterOn"] = "1" if on else "0"; return True
    def apply_effect(self, e):
        if e == "BLACK_DIAMOND":
            return self.apply_master(True)
        self.effect = e; self.store["effect"] = e
        if not self.new and e == "NONE" and self.master:
            self.master = False; self.store["masterOn"] = "0"
    def restart(self):
        eff = self.store.get("effect", "NONE")
        if eff == "BLACK_DIAMOND":
            self.effect = "NONE"
            self.master = True if self.new else False
            self.store.update(effect="NONE", masterOn="1" if self.new else "0")
        else:
            self.effect = eff
            self.master = self.store.get("masterOn", "0") == "1" and (
                self.new or eff != "NONE")
            if not self.new and eff == "NONE":
                self.store["masterOn"] = "0"
    @property
    def combo(self):
        return (self.effect, self.master)


old = State(new_logic=False)
check("状态机旧逻辑对照:原声开至臻被拦截",
      old.apply_master(True) is False and old.combo == ("NONE", False))
st = State()
seq = []
seq.append(("原声开至臻生效", st.apply_master(True) and st.combo == ("NONE", True)))
st.apply_effect("HIFI"); seq.append(("切音效组合恢复", st.combo == ("HIFI", True)))
st.apply_effect("NONE"); seq.append(("切原声保留至臻", st.combo == ("NONE", True)))
st.apply_effect("VOCAL"); seq.append(("切回音效自动恢复", st.combo == ("VOCAL", True)))
st.apply_effect("NONE"); st.restart()
seq.append(("重启恢复原声+至臻", st.combo == ("NONE", True)))
st.apply_master(False); seq.append(("原声关至臻", st.combo == ("NONE", False)))
st.apply_effect("LIVE"); st.apply_master(True)
seq.append(("音效+至臻", st.combo == ("LIVE", True)))
st.apply_master(False); seq.append(("音效单独", st.combo == ("LIVE", False)))
st.store.update(effect="BLACK_DIAMOND"); st.restart()
seq.append(("旧黑钻槽位迁移原声+至臻", st.combo == ("NONE", True)))
for name, ok in seq:
    check(f"状态机:{name}", ok)

# ---------- 三、方向比值(相对旧半量增量) ----------
old5 = [2.2 * .55, 0.6 * .55, -0.2 * .55, 1.6 * .55, 2.2 * .55]
old10 = [x * .55 for x in [0.7, 0.6, 0.3, -0.4, -0.3, 0.3, 0.8, 0.9, 0.9, 0.7]]
check("方向:低频增量为旧半量2.5-4倍",
      2.5 <= INC5[0] / old5[0] <= 4 and 2.5 <= INC10[1] / old10[1] <= 4
      and 2.5 <= INC10[2] / old10[2] <= 4,
      f"比值 {INC5[0]/old5[0]:.2f}/{INC10[1]/old10[1]:.2f}/{INC10[2]/old10[2]:.2f}")
check("方向:临场增量约旧半量1.7倍",
      abs(INC5[3] / old5[3] - 1.7) < 0.25 and abs(INC10[7] / old10[7] - 1.7) < 0.25,
      f"比值 {INC5[3]/old5[3]:.2f}/{INC10[7]/old10[7]:.2f}")
check("方向:空气增量约旧半量0.6倍",
      abs(INC5[4] / old5[4] - 0.6) < 0.15 and abs(INC10[9] / old10[9] - 0.6) < 0.15,
      f"比值 {INC5[4]/old5[4]:.2f}/{INC10[9]/old10[9]:.2f}")
check("方向:超低克制+浑浊净空保持",
      INC10[0] / old10[0] <= 1.2 and INC10[3] < 0 and INC10[4] < 0)
check("方向:makeup净增(普通约+2dB/超重约+1dB,不反扣)",
      abs(20 * math.log10(MAKEUP_OTHER) - 2) < 0.15
      and abs(20 * math.log10(MAKEUP_BASS) - 1) < 0.15
      and "p[7]*=0.92f" not in dsp)
check("方向:限幅天花板约0.84保留余量",
      abs(0.80 + CEIL_ADD - 0.84) < 0.005)
# 空间只加不减 + 全景/现场不削
for base in BASES:
    p0, p1 = params(base, False), params(base, True)
    spatial_ok = all(p1[i] >= p0[i] - 1e-9 for i in range(24)
                     if i not in (3, 7, 22, 23)
                     and not (base_of(base) == "BASS" and i in (5, 12, 18, 21)))
    check(f"空间只加不减:{base}", spatial_ok)
    check(f"makeup净增:{base}", p1[7] > p0[7],
          f"{20*math.log10(p1[7]/p0[7]):+.2f}dB")

# ---------- 四、合成信号三遍净效果 ----------
TARGETS = {"rms": 3.26, "low": 4.48, "pres": 6.21, "tp": -0.76}
for seed in (1, 2, 3):
    left, right = synth(seed)
    print(f"-- 第{seed}遍(seed={seed}) --")
    for base in BASES:
        m0 = metrics(*process(left, right, base, False))
        m1 = metrics(*process(left, right, base, True))
        d_rms = 20 * math.log10(m1["rms"] / m0["rms"])
        d_low = db_ratio(m1["low"], m0["low"])
        d_pres = db_ratio(m1["pres"], m0["pres"])
        d_vocal = db_ratio(m1["vocal"], m0["vocal"])
        d_air = db_ratio(m1["air"], m0["air"])
        print(f"  {base:12s} RMS{d_rms:+.2f}dB 低频{d_low:+.2f} 临场{d_pres:+.2f} "
              f"人声带{d_vocal:+.2f} 空气{d_air:+.2f} 真峰值{m1['tp_db']:.2f}dBTP")
        check(f"净增强:{base} 第{seed}遍",
              d_rms > 0.15 and d_low > 0 and d_pres > 0 and d_vocal > 0
              and m1["tp_db"] < 0,
              f"RMS{d_rms:+.2f} 低{d_low:+.2f} 临{d_pres:+.2f} TP{m1['tp_db']:.2f}")
        if base == "NONE":
            err = (abs(d_rms - TARGETS["rms"]), abs(d_low - TARGETS["low"]),
                   abs(d_pres - TARGETS["pres"]), abs(m1["tp_db"] - TARGETS["tp"]))
            print(f"  原声+至臻对齐误差 RMS{err[0]:.2f} 低频{err[1]:.2f} "
                  f"临场{err[2]:.2f} 真峰值{err[3]:.2f} (目标 RMS+3.26/低+4.48/临+6.21/TP-0.76)")
            check(f"原声+至臻对齐:第{seed}遍",
                  err[0] < 0.9 and err[1] < 1.1 and err[2] < 1.3 and err[3] < 0.7,
                  f"误差 {err[0]:.2f}/{err[1]:.2f}/{err[2]:.2f}/{err[3]:.2f}")

# ---------- 五、源码接线静态核查 ----------
check("源码:原声拦截toast已去", "至臻只能与音效叠加" not in main)
check("源码:开关判定只认masterOn", "val liujinOn=Player.masterOn " in main)
check("源码:fxLabel原声+至臻显示", 'if(Player.masterOn)" +至臻"' in main)
check("源码:切原声提示保留至臻", "已切原声，至臻保留" in main)
check("源码:bypass含!masterOn", "&&!masterOn" in dsp)
check("源码:applyMaster不拦截原声",
      "effect==Effect.NONE" not in player.split("fun applyMaster")[1].split("fun applyHeadphone")[0])
check("源码:applyEffect切原声不清至臻",
      'Store.putStr(it,"masterOn","0")' not in
      player.split("fun applyEffect")[1].split("fun applyMaster")[0])
check("源码:重启恢复不因原声清除",
      'else masterOn=Store.getStr(c,"masterOn","0")=="1"' in player)
check("源码:兜底链原声可开不绕过",
      "val master=masterOn //" in player
      and "headphone==Headphone.NONE&&!master" in player)
check("源码:兜底响度/混响含至臻",
      "PRESET_MEDIUMHALL" in player and "loudGain" in player)
check("源码:名字仍至臻母带", "至臻母带" in main and "至臻母带" in player)
gradle = (ROOT / "app/build.gradle.kts").read_text()
check("版本不变0.3.316/616",
      'versionName = "0.3.316"' in gradle and "versionCode = 616" in gradle)
for f in ("Dsp.kt", "Player.kt", "MainActivity.kt", "Lx.kt", "Speed.kt"):
    s = (SRC / f).read_text()
    check(f"{f}括号平衡", s.count("{") == s.count("}"),
          f"{s.count('{')}/{s.count('}')}")

print("RESULT", "ALL PASS" if not fails else f"FAIL {fails}")
sys.exit(1 if fails else 0)
