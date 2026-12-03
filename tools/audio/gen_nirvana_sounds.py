#!/usr/bin/env python3
"""
《日月同错》万业有日涅槃无枝 — v3.2 温润业火×深沉爆裂音效合成器。

全部生成 44100 Hz 单声道（Mono，支持 Minecraft 3D 空间定位）OGG Vorbis：
  - 彻底去除刺耳高频金属叮当/钟鸣，日常与挥砍以「温暖厚重的烈焰燃烧 + 枯木火星噼啪 + 沉稳风压」为主；
  - 蓄力爆发与「超级大蓄」保留震撼、浑厚、不刺耳的地震级低频爆裂与漫天火浪轰鸣！

产出 9 个 .ogg 文件：
  1. blade_slash_1.ogg / blade_slash_2.ogg : 沉重火焰斩风 + 烈焰吞吐 + 枯木火星 + 温暖低频震荡
  2. mirage_lock.ogg                       : 极轻柔干柴起火微响（零金属铃铛，绝不叮当！）
  3. mirage_decapitate.ogg                 : 干脆火锋破空爆燃 + 沉稳低频重坠（无刺耳金属尖啸）
  4. solar_charge.ogg                      : 炉火深燃渐炽 + 炭木细碎爆裂
  5. solar_ready.ogg                       : 超级大蓄满溢——厚重烈日深燃涌动（零叮咚提示音）
  6. solar_beam.ogg                        : 蓄力日炎柱——震地低频爆裂 + 厚重烈火洪流 + 山岩轰塌
  7. solar_overcharge.ogg                  : 超级大蓄涤空——瞬息真空 → 惊天超低频大爆 + 漫天业火狂啸
  8. great_sun_domain.ogg                  : 「此【日】」显化——浑厚地脉低鸣 + 苍穹烈火风声
"""

import math
import os
import subprocess
import tempfile
import wave
import numpy as np

SR = 44100
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT_DIR = os.path.join(ROOT, "src/main/resources/assets/wanyeyouri/sounds")
os.makedirs(OUT_DIR, exist_ok=True)


def fft_bandpass(x: np.ndarray, lo_hz: float, hi_hz: float, sr: int = SR) -> np.ndarray:
    n = len(x)
    freqs = np.fft.rfftfreq(n, 1.0 / sr)
    spec = np.fft.rfft(x)
    mask = np.ones_like(freqs)
    if lo_hz > 0:
        mask *= 1.0 / (1.0 + (lo_hz / np.maximum(freqs, 1e-3)) ** 4)
    if hi_hz > 0:
        mask *= 1.0 / (1.0 + (freqs / hi_hz) ** 4)
    return np.fft.irfft(spec * mask, n=n).astype(np.float32)


def time_varying_lpf(x: np.ndarray, cutoff_arr: np.ndarray, sr: int = SR) -> np.ndarray:
    out = np.empty_like(x, dtype=np.float32)
    dt = 1.0 / sr
    y = 0.0
    block = 64
    n = len(x)
    for start in range(0, n, block):
        end = min(n, start + block)
        fc = float(np.clip(cutoff_arr[start], 25.0, sr * 0.40))
        rc = 1.0 / (2.0 * math.pi * fc)
        alpha = dt / (rc + dt)
        for i in range(start, end):
            y += alpha * (float(x[i]) - y)
            out[i] = y
    return out


def add_warm_reverb(x: np.ndarray, wet: float = 0.24, decay: float = 0.45) -> np.ndarray:
    """温暖低通混响（裁掉刺耳高频回声，保留辽阔深沉空间感）。"""
    y = x.copy()
    delays_ms = [31.0, 53.0, 83.0, 127.0]
    for idx, ms in enumerate(delays_ms):
        d = int(SR * ms / 1000.0)
        gain = wet * (decay ** (idx * 0.6)) * (1.0 if idx % 2 == 0 else -0.82)
        if d < len(x):
            shifted = np.zeros_like(x)
            shifted[d:] = x[:-d]
            shifted = fft_bandpass(shifted, 32.0, 2600.0 - idx * 420.0)
            y += shifted * gain
    return y


def make_fire_crackle(rng: np.random.Generator, n: int, density: float = 0.0025) -> np.ndarray:
    """真实枯木炭火噼啪火星声（短促微爆，绝非高频刺耳白噪）。"""
    raw = (rng.random(n) < density).astype(np.float32) * rng.uniform(0.35, 1.0, n).astype(np.float32)
    raw *= rng.choice([-1.0, 1.0], size=n).astype(np.float32)
    # 模拟木炭脆裂短包络（~1.5ms）
    ker = np.exp(-np.arange(96, dtype=np.float32) / 18.0)
    pops = np.convolve(raw, ker, mode="same").astype(np.float32)
    return fft_bandpass(pops, 650.0, 4200.0)


def soft_clip(x: np.ndarray, drive: float = 1.25) -> np.ndarray:
    return np.tanh(x * drive) / np.tanh(drive)


def save_ogg(name: str, samples: np.ndarray, target_peak: float = 0.85):
    fade_in = min(int(SR * 0.006), len(samples) // 8)
    fade_out = min(int(SR * 0.08), len(samples) // 4)
    samples = np.nan_to_num(samples.astype(np.float32), nan=0.0, posinf=0.0, neginf=0.0)
    if fade_in > 0:
        samples[:fade_in] *= np.linspace(0.0, 1.0, fade_in, dtype=np.float32)
    if fade_out > 0:
        samples[-fade_out:] *= np.linspace(1.0, 0.0, fade_out, dtype=np.float32)

    peak = float(np.max(np.abs(samples)))
    if peak > 1e-6:
        samples = samples * (target_peak / peak)

    pcm = np.clip(samples * 32767.0, -32767, 32767).astype(np.int16)
    ogg_path = os.path.join(OUT_DIR, f"{name}.ogg")
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tf:
        wav_path = tf.name
    try:
        with wave.open(wav_path, "wb") as wf:
            wf.setnchannels(1)
            wf.setsampwidth(2)
            wf.setframerate(SR)
            wf.writeframes(pcm.tobytes())
        subprocess.run(
            ["ffmpeg", "-y", "-loglevel", "error", "-i", wav_path, "-ac", "1", "-ar", str(SR),
             "-c:a", "libvorbis", "-q:a", "5", ogg_path],
            check=True,
        )
        size_kb = os.path.getsize(ogg_path) / 1024.0
        print(f"Saved {ogg_path}  dur={len(samples)/SR:.2f}s  size={size_kb:.1f}KB")
    finally:
        if os.path.exists(wav_path):
            os.remove(wav_path)


def gen_blade_slash(variant: int):
    """纯粹沉厚火焰斩风 + 烈焰呼啸 + 枯木火星 + 温润低频冲击（零金属叮当声！）。"""
    rng = np.random.default_rng(1100 + variant)
    dur = 0.78
    n = int(SR * dur)
    t = np.linspace(0.0, dur, n, dtype=np.float32)
    noise = rng.standard_normal(n).astype(np.float32)

    # 1) 浑厚火焰风墙掠过（低→温中频→低，绝不尖锐刺耳）
    pitch_mul = 1.0 if variant == 1 else 0.86
    whoosh_fc = (140.0 + 1850.0 * np.exp(-((t - 0.12) / 0.095) ** 2)) * pitch_mul
    whoosh = time_varying_lpf(noise, whoosh_fc) * np.exp(-((t - 0.14) / 0.19) ** 2) * 1.15

    # 2) 炽焰爆燃呼啸（温暖火浪中频 280..1800Hz，带自然火焰抖动）
    flicker = 1.0 + 0.30 * np.sin(t * 28.0 + variant) + 0.18 * np.sin(t * 49.0)
    fire_roar = fft_bandpass(noise, 180.0, 2100.0) * flicker * np.exp(-np.maximum(0.0, t - 0.08) * 5.2) * (t > 0.05) * 0.72

    # 3) 裂地沉稳低频重斩（90Hz → 30Hz，浑厚不轰头）
    sub_t = np.maximum(0.0, t - 0.08)
    sub_f = 30.0 + 68.0 * np.exp(-sub_t * 18.0)
    sub = np.sin(2.0 * math.pi * np.cumsum(sub_f) / SR) * np.exp(-sub_t * 6.8) * (t > 0.08) * 0.75

    # 4) 焦木余烬噼啪尾韵
    crackle = make_fire_crackle(rng, n, density=0.0032) * np.exp(-t * 2.8) * 0.42

    mix = soft_clip(whoosh * 0.85 + fire_roar + sub + crackle, 1.25)
    mix = add_warm_reverb(mix, wet=0.22, decay=0.42)
    save_ogg(f"blade_slash_{variant}", mix, target_peak=0.80)


def gen_mirage_lock():
    """极轻柔的火焰微燃提示（纯火息与枯木火星，0% 铃铛/钟声！）。"""
    rng = np.random.default_rng(1202)
    dur = 0.42
    n = int(SR * dur)
    t = np.linspace(0.0, dur, n, dtype=np.float32)
    noise = rng.standard_normal(n).astype(np.float32)

    # 轻柔暖火涌起再熄落
    env = np.maximum(0.0, np.sin(np.clip(t / dur, 0.0, 1.0) * math.pi)) ** 1.3
    fc = 240.0 + 980.0 * env
    puff = time_varying_lpf(noise, fc) * env * 0.75
    crackle = make_fire_crackle(rng, n, density=0.0045) * env * 0.65
    warm_low = fft_bandpass(noise, 55.0, 220.0) * env * 0.55

    mix = soft_clip(puff + crackle + warm_low, 1.10)
    save_ogg("mirage_lock", mix, target_peak=0.68)


def gen_mirage_decapitate():
    """「万业蜃楼」极速火锋贯穿：短促吸气 → 烈焰激波破空 → 沉重低音落定（无刺耳尖啸！）。"""
    rng = np.random.default_rng(1303)
    dur = 1.15
    n = int(SR * dur)
    t = np.linspace(0.0, dur, n, dtype=np.float32)
    noise = rng.standard_normal(n).astype(np.float32)

    # 1) 0..0.055s 极短暖风倒吸
    inhale = fft_bandpass(noise, 260.0, 1900.0) * ((t / 0.055) ** 2.4) * (t < 0.055) * 0.48

    # 2) 0.055s 极速炽焰破空扫频（温暖而凌厉，上限压在 3.8kHz 以内绝不刺耳！）
    t0 = np.maximum(0.0, t - 0.055)
    active = (t >= 0.055).astype(np.float32)
    whip_fc = 3400.0 * np.exp(-t0 * 11.0) + 160.0
    whip = time_varying_lpf(noise, whip_fc) * np.exp(-t0 * 6.5) * active * 1.15
    flame_burst = fft_bandpass(noise, 220.0, 2400.0) * np.exp(-t0 * 5.0) * active * 0.78

    # 3) 深沉低音贯通冲击（115Hz → 26Hz）
    sub_f = 26.0 + 95.0 * np.exp(-t0 * 20.0)
    sub = np.sin(2.0 * math.pi * np.cumsum(sub_f) / SR) * np.exp(-t0 * 3.8) * active * 1.05

    # 4) 灼燃火星尾声
    crackle = make_fire_crackle(rng, n, density=0.0038) * np.exp(-t0 * 3.0) * active * 0.45

    mix = soft_clip(inhale + whip + flame_burst + sub + crackle, 1.32)
    mix = add_warm_reverb(mix, wet=0.28, decay=0.48)
    save_ogg("mirage_decapitate", mix, target_peak=0.84)


def gen_solar_charge():
    """蓄力：纯炉火深燃渐炽 + 炭木爆裂 + 低频地脉暖流（去掉刺耳电子升调！）。"""
    rng = np.random.default_rng(1404)
    dur = 1.40
    n = int(SR * dur)
    t = np.linspace(0.0, dur, n, dtype=np.float32)
    noise = rng.standard_normal(n).astype(np.float32)
    prog = t / dur

    # 温暖烈火翻腾渐强
    flicker = 1.0 + 0.22 * np.sin(t * 19.0) + 0.14 * np.sin(t * 33.0)
    fire_fc = 180.0 + 1650.0 * (prog ** 1.45)
    fire = time_varying_lpf(noise, fire_fc) * flicker * (0.22 + 0.85 * prog) * 0.88

    # 深沉暖炉低频涌动（52Hz → 92Hz，纯厚重底噪感，不嗡不吵）
    f_low = 52.0 + 42.0 * (prog ** 1.6)
    rumble = np.sin(2.0 * math.pi * np.cumsum(f_low) / SR) * (0.18 + 0.45 * prog)
    rumble += fft_bandpass(noise, 35.0, 140.0) * (0.30 + 0.70 * prog) * 0.65

    crackle = make_fire_crackle(rng, n, density=0.0055) * (0.35 + 0.65 * prog) * 0.58

    mix = soft_clip(fire + rumble + crackle, 1.20)
    mix = add_warm_reverb(mix, wet=0.22, decay=0.40)
    save_ogg("solar_charge", mix, target_peak=0.76)


def gen_solar_ready():
    """超级大蓄就绪：深沉烈火猛然一盛（厚重暖焰涌动，绝无叮咚提示音！）。"""
    rng = np.random.default_rng(1455)
    dur = 0.85
    n = int(SR * dur)
    t = np.linspace(0.0, dur, n, dtype=np.float32)
    noise = rng.standard_normal(n).astype(np.float32)

    swell = (1.0 - np.exp(-t * 14.0)) * np.exp(-np.maximum(0.0, t - 0.18) * 3.8)
    fc = 220.0 + 1900.0 * swell
    flame = time_varying_lpf(noise, fc) * swell * 0.95
    sub_f = 42.0 + 56.0 * np.exp(-t * 8.0)
    sub = np.sin(2.0 * math.pi * np.cumsum(sub_f) / SR) * swell * 0.85
    crackle = make_fire_crackle(rng, n, density=0.005) * swell * 0.50

    mix = soft_clip(flame + sub + crackle, 1.25)
    mix = add_warm_reverb(mix, wet=0.28, decay=0.48)
    save_ogg("solar_ready", mix, target_peak=0.84)


def gen_solar_beam():
    """普通蓄力「日炎」爆山轰鸣：震撼重低音爆裂 + 咆哮暖焰洪流 + 岩崩隆隆（强劲但不刺耳！）。"""
    rng = np.random.default_rng(1505)
    dur = 2.45
    n = int(SR * dur)
    t = np.linspace(0.0, dur, n, dtype=np.float32)
    noise = rng.standard_normal(n).astype(np.float32)

    # 1) 地震初爆（118Hz → 24Hz）
    boom_f = 24.0 + 96.0 * np.exp(-t * 13.0)
    boom = np.sin(2.0 * math.pi * np.cumsum(boom_f) / SR) * np.exp(-t * 1.70) * 1.35

    # 2) 漫天咆哮业火洪流（上限压在 3.6kHz，极具厚度与燃烧张力！）
    roar_env = (1.0 - np.exp(-t * 26.0)) * np.exp(-np.maximum(0.0, t - 0.65) * 1.45)
    roar_fc = 340.0 + 2250.0 * np.exp(-t * 1.15) + 320.0 * np.sin(t * 18.0)
    roar = time_varying_lpf(noise, roar_fc) * roar_env * 1.10

    # 3) 深层地鸣与山体波浪坍塌
    rumble = fft_bandpass(noise, 28.0, 175.0) * (1.0 + 0.40 * np.sin(t * 13.0)) * np.exp(-t * 1.05) * 1.20
    rock_hits = np.zeros(n, dtype=np.float32)
    for k in range(8):
        tk = 0.08 + k * 0.14
        dt = np.maximum(0.0, t - tk)
        m = (t >= tk).astype(np.float32)
        rock_hits += fft_bandpass(noise, 75.0, 580.0) * np.exp(-dt * 11.0) * m * (0.46 * (0.86 ** k))

    crackle = make_fire_crackle(rng, n, density=0.0045) * roar_env * 0.42

    mix = soft_clip(boom + roar + rumble + rock_hits + crackle, 1.55)
    mix = add_warm_reverb(mix, wet=0.34, decay=0.55)
    save_ogg("solar_beam", mix, target_peak=0.92)


def gen_solar_overcharge():
    """超级大蓄「涤空」：0.09s 极寂真空 → 毁天灭地超低频震爆 → 漫天野火吞山与连环地崩！"""
    rng = np.random.default_rng(1599)
    dur = 3.40
    n = int(SR * dur)
    t = np.linspace(0.0, dur, n, dtype=np.float32)
    noise = rng.standard_normal(n).astype(np.float32)

    # 1) 0..0.09s 万籁俱寂前的烈焰倒吸
    inhale = fft_bandpass(noise, 120.0, 1400.0) * ((t / 0.09) ** 2.8) * (t < 0.09) * 0.60

    # 2) 0.09s 惊天核爆级低频冲击波（145Hz → 19Hz，穿透感拉满！）
    t0 = np.maximum(0.0, t - 0.09)
    act = (t >= 0.09).astype(np.float32)
    boom_f = 19.0 + 130.0 * np.exp(-t0 * 11.0)
    boom = np.sin(2.0 * math.pi * np.cumsum(boom_f) / SR) * np.exp(-t0 * 1.15) * act * 1.55

    # 二次余震重击（0.28s）
    t2 = np.maximum(0.0, t - 0.28)
    act2 = (t >= 0.28).astype(np.float32)
    boom2 = np.sin(2.0 * math.pi * np.cumsum(22.0 + 75.0 * np.exp(-t2 * 14.0)) / SR) * np.exp(-t2 * 1.6) * act2 * 0.90

    # 3) 吞噬天地的巨型火焰海啸咆哮（厚重低中频，毫无刺耳啸叫！）
    roar_env = (1.0 - np.exp(-t0 * 24.0)) * np.exp(-np.maximum(0.0, t0 - 1.05) * 1.15) * act
    roar_fc = 320.0 + 2400.0 * np.exp(-t0 * 0.85) + 380.0 * np.sin(t0 * 15.0)
    roar = time_varying_lpf(noise, roar_fc) * roar_env * 1.20

    # 4) 远方连绵山脉被清空的波浪地崩
    rumble = fft_bandpass(noise, 24.0, 160.0) * (1.0 + 0.45 * np.sin(t0 * 11.0)) * np.exp(-t0 * 0.82) * act * 1.35
    collapse = np.zeros(n, dtype=np.float32)
    for k in range(12):
        tk = 0.14 + k * 0.16
        dt = np.maximum(0.0, t - tk)
        m = (t >= tk).astype(np.float32)
        collapse += fft_bandpass(noise, 60.0, 480.0) * np.exp(-dt * 9.0) * m * (0.50 * (0.88 ** k))

    crackle = make_fire_crackle(rng, n, density=0.0052) * roar_env * 0.45

    mix = soft_clip(inhale + boom + boom2 + roar + rumble + collapse + crackle, 1.65)
    mix = add_warm_reverb(mix, wet=0.38, decay=0.60)
    save_ogg("solar_overcharge", mix, target_peak=0.95)


def gen_great_sun_domain():
    """「此【日】」领域显化：苍穹烈焰长风 + 沉稳低频地脉共鸣（去掉叮当高频钟鸣！）。"""
    rng = np.random.default_rng(1606)
    dur = 2.40
    n = int(SR * dur)
    t = np.linspace(0.0, dur, n, dtype=np.float32)
    noise = rng.standard_normal(n).astype(np.float32)

    # 深沉炽烈的高空烈火呼啸
    wind_env = (1.0 - np.exp(-t * 7.5)) * np.exp(-np.maximum(0.0, t - 0.55) * 1.05)
    wind_fc = 200.0 + 1350.0 * np.exp(-((t - 0.45) / 0.65) ** 2)
    wind = time_varying_lpf(noise, wind_fc) * wind_env * 0.95

    # 温暖沉稳低音鼓/地脉共鸣（只有基频 55Hz 与温和 110Hz，零刺耳金属泛音！）
    attack = 1.0 - np.exp(-t * 24.0)
    hearth = (np.sin(2.0 * math.pi * 55.0 * t) * 0.68 * np.exp(-t * 1.15)
              + np.sin(2.0 * math.pi * 110.0 * t) * 0.24 * np.exp(-t * 1.80)) * attack

    sub = fft_bandpass(noise, 30.0, 145.0) * wind_env * 0.80
    crackle = make_fire_crackle(rng, n, density=0.0042) * wind_env * 0.42

    mix = soft_clip(wind + hearth + sub + crackle, 1.25)
    mix = add_warm_reverb(mix, wet=0.32, decay=0.52)
    save_ogg("great_sun_domain", mix, target_peak=0.84)


def gen_causal_strike():
    """因果律之罚：悄无声息、冷冽霸道——极寂真空吸气 → 冷冽静电脆响 → 深不见底的极低频压迫（无嘈杂俗套雷鸣！）。"""
    rng = np.random.default_rng(1701)
    dur = 1.85
    n = int(SR * dur)
    t = np.linspace(0.0, dur, n, dtype=np.float32)
    noise = rng.standard_normal(n).astype(np.float32)

    hush = fft_bandpass(noise, 180.0, 900.0) * ((t / 0.11) ** 3.0) * (t < 0.11) * 0.25
    t0 = np.maximum(0.0, t - 0.11)
    act = (t >= 0.11).astype(np.float32)

    arc = make_fire_crackle(rng, n, density=0.0085) * np.exp(-t0 * 2.8) * act * 0.72
    cold_air = fft_bandpass(noise, 450.0, 3200.0) * np.exp(-t0 * 7.5) * act * 0.42
    sub_f = 18.0 + 72.0 * np.exp(-t0 * 10.0)
    sub = np.sin(2.0 * math.pi * np.cumsum(sub_f) / SR) * np.exp(-t0 * 1.45) * act * 1.35
    hum = np.sin(2.0 * math.pi * 62.0 * t0) * np.exp(-t0 * 1.8) * act * 0.35

    mix = soft_clip(hush + arc + cold_air + sub + hum, 1.25)
    mix = add_warm_reverb(mix, wet=0.36, decay=0.58)
    save_ogg("causal_strike", mix, target_peak=0.84)


def gen_causal_rewind():
    """因果律修正回放：世界倒带时的静谧扫描风息 + 逆向流动微光。"""
    rng = np.random.default_rng(1702)
    dur = 2.80
    n = int(SR * dur)
    t = np.linspace(0.0, dur, n, dtype=np.float32)
    noise = rng.standard_normal(n).astype(np.float32)

    env = np.maximum(0.0, np.sin(np.clip(t / dur, 0.0, 1.0) * math.pi)) ** 0.7
    fc = 220.0 + 1600.0 * (0.5 + 0.5 * np.sin(t * 4.2)) * env
    sweep = time_varying_lpf(noise, fc) * env * 0.62
    pad = (np.sin(2.0 * math.pi * 110.0 * t) * 0.25
           + np.sin(2.0 * math.pi * 165.0 * t) * 0.16
           + np.sin(2.0 * math.pi * 220.0 * t) * 0.10) * env
    crackle_rev = make_fire_crackle(rng, n, density=0.004)[::-1].copy() * env * 0.45

    mix = soft_clip(sweep + pad + crackle_rev, 1.15)
    mix = add_warm_reverb(mix, wet=0.38, decay=0.55)
    save_ogg("causal_rewind", mix, target_peak=0.74)


def gen_temporal_slash():
    """斩三世（过去/未来虚影斩断）：时间折裂脆响 + 温暖逆焰斩风。"""
    rng = np.random.default_rng(1703)
    dur = 0.95
    n = int(SR * dur)
    t = np.linspace(0.0, dur, n, dtype=np.float32)
    noise = rng.standard_normal(n).astype(np.float32)

    rev_whoosh = time_varying_lpf(noise, 180.0 + 2200.0 * np.exp(-((t - 0.14) / 0.09) ** 2)) * np.exp(-((t - 0.15) / 0.16) ** 2)
    snap = fft_bandpass(noise, 600.0, 3400.0) * np.exp(-np.maximum(0.0, t - 0.10) * 18.0) * (t >= 0.10) * 0.85
    sub = np.sin(2.0 * math.pi * np.cumsum(30.0 + 85.0 * np.exp(-np.maximum(0.0, t - 0.10) * 18.0)) / SR) * np.exp(-np.maximum(0.0, t - 0.10) * 5.0) * (t >= 0.10) * 0.92
    mix = soft_clip(rev_whoosh * 0.78 + snap + sub, 1.28)
    mix = add_warm_reverb(mix, wet=0.30, decay=0.48)
    save_ogg("temporal_slash", mix, target_peak=0.82)


def gen_trirealm_open():
    """三界同观展开：三重维面撕裂 + 沉稳炽橙业火立场共鸣。"""
    rng = np.random.default_rng(1704)
    dur = 1.60
    n = int(SR * dur)
    t = np.linspace(0.0, dur, n, dtype=np.float32)
    noise = rng.standard_normal(n).astype(np.float32)

    env = (1.0 - np.exp(-t * 16.0)) * np.exp(-np.maximum(0.0, t - 0.35) * 1.9)
    roar = time_varying_lpf(noise, 240.0 + 1850.0 * env) * env * 0.92
    sub = np.sin(2.0 * math.pi * (44.0 + 64.0 * np.exp(-t * 9.0)) * t) * env * 0.95
    crackle = make_fire_crackle(rng, n, density=0.0045) * env * 0.45
    mix = soft_clip(roar + sub + crackle, 1.25)
    mix = add_warm_reverb(mix, wet=0.32, decay=0.52)
    save_ogg("trirealm_open", mix, target_peak=0.84)


if __name__ == "__main__":
    gen_blade_slash(1)
    gen_blade_slash(2)
    gen_mirage_lock()
    gen_mirage_decapitate()
    gen_solar_charge()
    gen_solar_ready()
    gen_solar_beam()
    gen_solar_overcharge()
    gen_great_sun_domain()
    gen_causal_strike()
    gen_causal_rewind()
    gen_temporal_slash()
    gen_trirealm_open()
    print("All v4.0 warm-fire, causal-law & tri-realm OGG sound effects generated successfully.")
