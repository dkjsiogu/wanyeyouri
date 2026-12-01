#!/usr/bin/env python3
"""
《日月同错》万业有日涅槃无枝 — 电影级国漫水墨业火自定义音效合成器。

全部生成 44100 Hz 单声道（Mono，支持 Minecraft 3D 空间衰减定位）OGG Vorbis 音效：
  1. blade_slash_1.ogg / blade_slash_2.ogg : 重刃破空斩风 + 烈焰嘶鸣 + 裂地低频冲击
  2. mirage_lock.ogg                       : 「万业蜃楼」空间撕裂墨响 + 诡谲暗钟锁定共鸣
  3. mirage_decapitate.ogg                 : 「万业蜃楼 · 破法枭首」真空吸气 → 超音速音爆鞭响 + 锋锐鸣斩 + 重低音震落
  4. solar_charge.ogg                      : 蓄力烈日共鸣升调 + 枯木炽燃爆裂
  5. solar_beam.ogg                        : 「涅槃日炎柱 · 摧山倒海」地震级低频爆裂 + 咆哮业火洪流 + 山岩崩塌轰鸣
  6. great_sun_domain.ogg                  : 「此【日】」领域古铜洪钟震响 + 苍穹烈日风啸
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
    """一阶平滑扫频低通（用来制造极具电影感的刀风与火焰扫频呼啸）。"""
    out = np.empty_like(x, dtype=np.float32)
    dt = 1.0 / sr
    y = 0.0
    # 分块近似提速同时保持丝滑扫频
    block = 64
    n = len(x)
    for start in range(0, n, block):
        end = min(n, start + block)
        fc = float(np.clip(cutoff_arr[start], 25.0, sr * 0.42))
        rc = 1.0 / (2.0 * math.pi * fc)
        alpha = dt / (rc + dt)
        for i in range(start, end):
            y += alpha * (float(x[i]) - y)
            out[i] = y
    return out


def add_reverb(x: np.ndarray, wet: float = 0.30, decay: float = 0.48) -> np.ndarray:
    """轻量多延迟梳状混响，赋予古钟/枭首/洪流辽阔的史诗空间感。"""
    y = x.copy()
    delays_ms = [29.0, 47.0, 73.0, 113.0, 167.0]
    for idx, ms in enumerate(delays_ms):
        d = int(SR * ms / 1000.0)
        gain = wet * (decay ** (idx * 0.55)) * (1.0 if idx % 2 == 0 else -0.85)
        if d < len(x):
            shifted = np.zeros_like(x)
            shifted[d:] = x[:-d]
            # 高频随延迟微弱衰减更像真实大殿/峡谷回声
            shifted = fft_bandpass(shifted, 40.0, 5200.0 - idx * 650.0)
            y += shifted * gain
    return y


def soft_clip(x: np.ndarray, drive: float = 1.35) -> np.ndarray:
    return np.tanh(x * drive) / np.tanh(drive)


def save_ogg(name: str, samples: np.ndarray):
    # 淡入淡出防爆音 + 峰值归一化到 -0.8 dB
    fade_in = min(int(SR * 0.004), len(samples) // 8)
    fade_out = min(int(SR * 0.06), len(samples) // 4)
    samples = samples.astype(np.float32).copy()
    if fade_in > 0:
        samples[:fade_in] *= np.linspace(0.0, 1.0, fade_in, dtype=np.float32)
    if fade_out > 0:
        samples[-fade_out:] *= np.linspace(1.0, 0.0, fade_out, dtype=np.float32)

    peak = float(np.max(np.abs(samples)))
    if peak > 1e-6:
        samples = samples * (0.91 / peak)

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
    rng = np.random.default_rng(100 + variant)
    dur = 0.72
    n = int(SR * dur)
    t = np.linspace(0.0, dur, n, dtype=np.float32)

    # 1) 重刃撕裂空气呼啸（低→高→低极速扫频）
    noise = rng.standard_normal(n).astype(np.float32)
    pitch_mul = 1.0 if variant == 1 else 0.88
    whoosh_fc = (220.0 + 3600.0 * np.exp(-((t - 0.11) / 0.075) ** 2)) * pitch_mul
    whoosh = time_varying_lpf(noise, whoosh_fc) * np.exp(-((t - 0.13) / 0.16) ** 2) * 1.15

    # 2) 炽焰爆燃尖啸与金属锋鸣（4kHz 锐利锋芒）
    edge = fft_bandpass(noise, 1800.0 * pitch_mul, 8200.0) * np.exp(-np.maximum(0, t - 0.07) * 9.5) * (t > 0.055)
    ring_f = (940.0 if variant == 1 else 780.0) * np.exp(-t * 1.4)
    ring = (np.sin(2.0 * math.pi * np.cumsum(ring_f) / SR) * 0.22
            + np.sin(2.0 * math.pi * np.cumsum(ring_f * 2.41) / SR) * 0.11) * np.exp(-np.maximum(0, t - 0.07) * 8.0) * (t > 0.065)

    # 3) 裂地低频重斩冲击（115Hz → 36Hz 重锤低音！）
    sub_t = np.maximum(0.0, t - 0.07)
    sub_f = 34.0 + 95.0 * np.exp(-sub_t * 22.0)
    sub = np.sin(2.0 * math.pi * np.cumsum(sub_f) / SR) * np.exp(-sub_t * 7.5) * (t > 0.07) * 0.85

    # 4) 灼木火星噼啪尾音
    crackle = (rng.random(n) > 0.9965).astype(np.float32) * rng.uniform(-1, 1, n).astype(np.float32)
    crackle = fft_bandpass(crackle, 2200.0, 9500.0) * np.exp(-t * 3.8) * 1.6

    mix = soft_clip(whoosh * 0.75 + edge * 0.52 + ring + sub + crackle * 0.45, 1.45)
    mix = add_reverb(mix, wet=0.26, decay=0.45)
    save_ogg(f"blade_slash_{variant}", mix)


def gen_mirage_lock():
    rng = np.random.default_rng(202)
    dur = 0.55
    n = int(SR * dur)
    t = np.linspace(0.0, dur, n, dtype=np.float32)

    # 诡谲墨枝裂隙展开声：极锐水墨撕纸瞬态 + 幽深空灵暗钟共鸣
    noise = rng.standard_normal(n).astype(np.float32)
    tear = fft_bandpass(noise, 1400.0, 7500.0) * np.exp(-t * 24.0) * 0.65
    bell = (np.sin(2.0 * math.pi * 293.66 * t) * 0.35
            + np.sin(2.0 * math.pi * 587.33 * t) * 0.20
            + np.sin(2.0 * math.pi * 880.0 * t) * 0.14
            + np.sin(2.0 * math.pi * 1396.9 * t) * 0.08) * np.exp(-t * 6.5) * (1.0 - np.exp(-t * 95.0))
    sub = np.sin(2.0 * math.pi * (55.0 + 40.0 * np.exp(-t * 18.0)) * t) * np.exp(-t * 9.0) * 0.42
    mix = add_reverb(soft_clip(tear + bell + sub, 1.2), wet=0.35, decay=0.52)
    save_ogg("mirage_lock", mix)


def gen_mirage_decapitate():
    """「万业蜃楼 · 破法枭首」标志性超音速斩首音效：吸气静默 → 音爆鞭响 → 锐利一闪清鸣 → 地震级深沉低音震落！"""
    rng = np.random.default_rng(303)
    dur = 1.45
    n = int(SR * dur)
    t = np.linspace(0.0, dur, n, dtype=np.float32)
    noise = rng.standard_normal(n).astype(np.float32)

    # 1) 0..0.06s 极短倒吸空间撕裂预兆（反向包络！）
    inhale_mask = (t < 0.065).astype(np.float32)
    inhale = fft_bandpass(noise, 700.0, 5200.0) * ((t / 0.065) ** 2.6) * inhale_mask * 0.55

    # 2) 0.065s 超音速剑尖破空音爆瞬态（极强高频脆裂 + 急坠冲击波）
    t0 = np.maximum(0.0, t - 0.065)
    active = (t >= 0.065).astype(np.float32)
    crack = fft_bandpass(noise, 1200.0, 11500.0) * np.exp(-t0 * 32.0) * active * 1.45
    whip_fc = 6800.0 * np.exp(-t0 * 14.0) + 180.0
    whip = time_varying_lpf(noise, whip_fc) * np.exp(-t0 * 7.5) * active * 0.95

    # 3) 极致锐利的居合/枭首金属神兵清鸣（动漫一闪斩杀灵魂！）
    shear_f1 = 2150.0 * (1.0 - 0.04 * t0)
    shear_f2 = 3420.0 * (1.0 - 0.03 * t0)
    shear_f3 = 5280.0 * (1.0 - 0.05 * t0)
    shear = (np.sin(2.0 * math.pi * np.cumsum(shear_f1) / SR) * 0.24
             + np.sin(2.0 * math.pi * np.cumsum(shear_f2) / SR) * 0.16
             + np.sin(2.0 * math.pi * np.cumsum(shear_f3) / SR) * 0.09) * np.exp(-t0 * 4.2) * active

    # 4) 0.07s 因果断首超重低音震落（140Hz → 26Hz，听着胸口发震！）
    sub_f = 26.0 + 128.0 * np.exp(-t0 * 24.0)
    sub = np.sin(2.0 * math.pi * np.cumsum(sub_f) / SR) * np.exp(-t0 * 3.1) * active * 1.25

    # 5) 幽远暗钟残响尾韵
    chime = (np.sin(2.0 * math.pi * 196.0 * t0) * 0.20
             + np.sin(2.0 * math.pi * 392.0 * t0) * 0.10) * np.exp(-t0 * 2.4) * active

    mix = soft_clip(inhale + crack + whip + shear + sub + chime, 1.55)
    mix = add_reverb(mix, wet=0.38, decay=0.58)
    save_ogg("mirage_decapitate", mix)


def gen_solar_charge():
    rng = np.random.default_rng(404)
    dur = 1.25
    n = int(SR * dur)
    t = np.linspace(0.0, dur, n, dtype=np.float32)
    noise = rng.standard_normal(n).astype(np.float32)

    prog = t / dur
    # 太阳炉芯共振升调（80Hz → 210Hz）+ 灼木火浪涌升
    f_base = 82.0 + 135.0 * (prog ** 1.5)
    hum = (np.sin(2.0 * math.pi * np.cumsum(f_base) / SR) * 0.42
           + np.sin(2.0 * math.pi * np.cumsum(f_base * 1.5) / SR) * 0.24
           + np.sin(2.0 * math.pi * np.cumsum(f_base * 2.98) / SR) * 0.12) * (0.25 + 0.75 * prog)

    fire_fc = 260.0 + 2600.0 * (prog ** 1.7)
    fire = time_varying_lpf(noise, fire_fc) * (0.20 + 0.85 * prog) * 0.65
    crackle = (rng.random(n) > 0.994).astype(np.float32) * rng.uniform(-1, 1, n).astype(np.float32)
    crackle = fft_bandpass(crackle, 2400.0, 9000.0) * (0.3 + 0.7 * prog) * 1.8

    mix = soft_clip(hum + fire + crackle * 0.35, 1.3)
    mix = add_reverb(mix, wet=0.28, decay=0.45)
    save_ogg("solar_charge", mix)


def gen_solar_beam():
    """「涅槃日炎柱 · 摧山倒海」爆山级毁天灭地音效：惊天巨震 + 咆哮业火洪流 + 山体崩塌隆隆声！"""
    rng = np.random.default_rng(505)
    dur = 2.40
    n = int(SR * dur)
    t = np.linspace(0.0, dur, n, dtype=np.float32)
    noise = rng.standard_normal(n).astype(np.float32)

    # 1) 惊天地震初爆（115Hz 急坠至 24Hz，持续震撼！）
    boom_f = 24.0 + 98.0 * np.exp(-t * 14.0)
    boom = np.sin(2.0 * math.pi * np.cumsum(boom_f) / SR) * np.exp(-t * 1.75) * 1.30

    # 2) 喷涌万丈的咆哮等离子/业火洪流（中频厚重咆哮 + 高频炙烈喷焰）
    roar_env = (1.0 - np.exp(-t * 28.0)) * np.exp(-np.maximum(0.0, t - 0.55) * 1.55)
    roar_fc = 420.0 + 2900.0 * np.exp(-t * 1.3) + 450.0 * np.sin(t * 22.0)
    roar = time_varying_lpf(noise, roar_fc) * roar_env * 1.05
    sizzle = fft_bandpass(noise, 2600.0, 9800.0) * roar_env * 0.42

    # 3) 摧山碎岩轰塌脉冲（沿时间波浪式爆裂！）
    rumble = fft_bandpass(noise, 32.0, 185.0) * (1.0 + 0.45 * np.sin(t * 15.0)) * np.exp(-t * 1.1) * 1.15
    rock_hits = np.zeros(n, dtype=np.float32)
    for k in range(7):
        tk = 0.08 + k * 0.14
        dt = np.maximum(0.0, t - tk)
        m = (t >= tk).astype(np.float32)
        rock_hits += fft_bandpass(noise, 90.0, 750.0) * np.exp(-dt * 12.0) * m * (0.48 * (0.85 ** k))

    # 4) 洪荒神威和声暗涌
    choir = (np.sin(2.0 * math.pi * 65.4 * t) * 0.26
             + np.sin(2.0 * math.pi * 98.0 * t) * 0.18
             + np.sin(2.0 * math.pi * 130.8 * t) * 0.14) * roar_env

    mix = soft_clip(boom + roar + sizzle + rumble + rock_hits + choir, 1.65)
    mix = add_reverb(mix, wet=0.40, decay=0.60)
    save_ogg("solar_beam", mix)


def gen_great_sun_domain():
    """「此【日】」领域展开：亘古洪荒青铜巨钟深鸣 + 苍穹烈日炽风！"""
    rng = np.random.default_rng(606)
    dur = 2.60
    n = int(SR * dur)
    t = np.linspace(0.0, dur, n, dtype=np.float32)
    noise = rng.standard_normal(n).astype(np.float32)

    # 洪荒巨钟泛音列（非整数泛音带来极强东方史诗压迫感！）
    partials = [
        (68.0,  0.65, 1.05),
        (136.5, 0.42, 1.35),
        (208.0, 0.28, 1.75),
        (281.0, 0.22, 2.20),
        (418.0, 0.14, 2.85),
        (612.0, 0.08, 3.60),
    ]
    gong = np.zeros(n, dtype=np.float32)
    attack = 1.0 - np.exp(-t * 42.0)
    for freq, amp, dec in partials:
        gong += np.sin(2.0 * math.pi * freq * t) * amp * np.exp(-t * dec) * attack

    # 天穹业火风啸与地脉震动
    wind_env = (1.0 - np.exp(-t * 8.0)) * np.exp(-t * 0.95)
    wind = time_varying_lpf(noise, 280.0 + 1600.0 * np.exp(-((t - 0.45) / 0.55) ** 2)) * wind_env * 0.65
    sub = np.sin(2.0 * math.pi * (34.0 + 48.0 * np.exp(-t * 10.0)) * t) * np.exp(-t * 1.4) * 0.72

    mix = soft_clip(gong + wind + sub, 1.35)
    mix = add_reverb(mix, wet=0.45, decay=0.65)
    save_ogg("great_sun_domain", mix)


if __name__ == "__main__":
    gen_blade_slash(1)
    gen_blade_slash(2)
    gen_mirage_lock()
    gen_mirage_decapitate()
    gen_solar_charge()
    gen_solar_beam()
    gen_great_sun_domain()
    print("All v3.1 cinematic guoman OGG sound effects generated successfully.")
