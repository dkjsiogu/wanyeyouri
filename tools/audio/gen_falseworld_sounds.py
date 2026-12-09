#!/usr/bin/env python3
"""Procedural cinema-grade 44100 Hz Mono OGG sound generator for 破迷除信剑 & 假世真界预取身."""

from pathlib import Path
import subprocess
import tempfile
import wave
import numpy as np

ROOT = Path(__file__).resolve().parents[2]
SOUNDS_DIR = ROOT / "src/main/resources/assets/wanyeyouri/sounds"
SOUNDS_DIR.mkdir(parents=True, exist_ok=True)
SR = 44100


def lowpass(sig, cutoff_hz):
    freqs = np.fft.rfftfreq(len(sig), 1.0 / SR)
    spec = np.fft.rfft(sig)
    gain = 1.0 / np.sqrt(1.0 + (freqs / max(1.0, cutoff_hz)) ** 4)
    return np.fft.irfft(spec * gain, n=len(sig))


def bandpass(sig, lo_hz, hi_hz):
    freqs = np.fft.rfftfreq(len(sig), 1.0 / SR)
    spec = np.fft.rfft(sig)
    lo = 1.0 / np.sqrt(1.0 + (max(1.0, lo_hz) / np.maximum(1.0, freqs)) ** 4)
    hi = 1.0 / np.sqrt(1.0 + (freqs / max(1.0, hi_hz)) ** 4)
    return np.fft.irfft(spec * lo * hi, n=len(sig))


def write_ogg(name: str, samples: np.ndarray, peak=0.88):
    arr = np.nan_to_num(samples.astype(np.float64), nan=0.0, posinf=0.0, neginf=0.0)
    mx = np.max(np.abs(arr))
    if mx > 1e-6:
        arr = arr * (peak / mx)
    pcm = np.clip(arr * 32767.0, -32767, 32767).astype(np.int16)
    out_ogg = SOUNDS_DIR / f"{name}.ogg"
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=True) as tmp:
        with wave.open(tmp.name, "wb") as wf:
            wf.setnchannels(1)
            wf.setsampwidth(2)
            wf.setframerate(SR)
            wf.writeframes(pcm.tobytes())
        subprocess.run(
            ["ffmpeg", "-y", "-v", "error", "-i", tmp.name, "-ac", "1", "-ar", str(SR),
             "-c:a", "libvorbis", "-q:a", "5", str(out_ogg)],
            check=True,
        )
    print(f"wrote {out_ogg.relative_to(ROOT)} ({len(pcm) / SR:.2f}s)")


def gen_pomi_slash():
    dur = 0.55
    t = np.linspace(0.0, dur, int(SR * dur), endpoint=False)
    rng = np.random.default_rng(11)
    noise = rng.standard_normal(len(t))
    # Crisp Jian wind whip + warm flame hiss + low steel body resonance
    whip = bandpass(noise, 450, 3200) * np.exp(-t * 8.5) * np.sin(np.minimum(1.0, t / 0.04) * np.pi * 0.5)
    steel_f = 520.0 * np.exp(-t * 4.5) + 190.0
    steel = np.sin(2.0 * np.pi * np.cumsum(steel_f) / SR) * np.exp(-t * 9.0) * 0.45
    flame = lowpass(noise, 950) * np.exp(-t * 5.2) * 0.55
    thump = np.sin(2.0 * np.pi * np.cumsum(145.0 * np.exp(-t * 14.0) + 42.0) / SR) * np.exp(-t * 11.0) * 0.65
    write_ogg("pomi_slash", whip * 0.9 + steel + flame + thump, peak=0.86)


def gen_pomi_volley():
    dur = 0.78
    t = np.linspace(0.0, dur, int(SR * dur), endpoint=False)
    rng = np.random.default_rng(22)
    sig = np.zeros_like(t)
    # 5 staggered Borrow-Treasure spirit blades materializing & launching cleanly
    for i in range(5):
        t0 = 0.02 + i * 0.068
        dt = np.maximum(0.0, t - t0)
        on = (t >= t0).astype(np.float64)
        freq = (860.0 + i * 95.0) * np.exp(-dt * 7.0) + 320.0
        tone = np.sin(2.0 * np.pi * np.cumsum(freq * on) / SR) * np.exp(-dt * 12.0) * on
        whoosh = bandpass(rng.standard_normal(len(t)), 600, 2900) * np.exp(-dt * 14.0) * on
        sig += (tone * 0.35 + whoosh * 0.65)
    sub = np.sin(2.0 * np.pi * 92.0 * t) * np.exp(-t * 5.0) * 0.4
    write_ogg("pomi_volley", lowpass(sig + sub, 4200), peak=0.84)


def gen_pomi_lance():
    dur = 1.15
    t = np.linspace(0.0, dur, int(SR * dur), endpoint=False)
    rng = np.random.default_rng(33)
    noise = rng.standard_normal(len(t))
    # Brief 70ms vacuum suck -> massive piercing lance boom + blazing jet roar
    suck = bandpass(noise, 280, 1400) * np.exp(-((t - 0.04) / 0.03) ** 2) * 0.4
    dt = np.maximum(0.0, t - 0.065)
    on = (t >= 0.065).astype(np.float64)
    boom_f = 165.0 * np.exp(-dt * 7.5) + 34.0
    boom = np.sin(2.0 * np.pi * np.cumsum(boom_f * on) / SR) * np.exp(-dt * 3.8) * on * 1.15
    roar = bandpass(noise, 180, 2600) * np.exp(-dt * 3.0) * on * 0.85
    edge = np.sin(2.0 * np.pi * np.cumsum((980.0 * np.exp(-dt * 10.0) + 240.0) * on) / SR) * np.exp(-dt * 6.5) * on * 0.28
    write_ogg("pomi_lance", lowpass(suck + boom + roar + edge, 4000), peak=0.90)


def gen_pomi_retreat():
    """「退！」: sharp sword-plant snap -> spiraling emerald vortex collapse -> crisp reverse blink."""
    dur = 0.72
    t = np.linspace(0.0, dur, int(SR * dur), endpoint=False)
    rng = np.random.default_rng(44)
    noise = rng.standard_normal(len(t))
    # Initial sharp cut + rising spiral swirl + hollow snap
    cut = bandpass(noise, 500, 3100) * np.exp(-t * 16.0) * 0.85
    swirl_f = 220.0 + 540.0 * np.power(np.clip(t / dur, 0.0, 1.0), 1.6)
    swirl = np.sin(2.0 * np.pi * np.cumsum(swirl_f) / SR) * np.sin(np.pi * np.clip(t / 0.55, 0.0, 1.0)) * 0.42
    wind = bandpass(noise, 300, 2200) * np.exp(-((t - 0.26) / 0.14) ** 2) * 0.72
    snap_dt = np.maximum(0.0, t - 0.34)
    snap_on = (t >= 0.34).astype(np.float64)
    snap = np.sin(2.0 * np.pi * np.cumsum((190.0 * np.exp(-snap_dt * 18.0) + 48.0) * snap_on) / SR) * np.exp(-snap_dt * 9.0) * snap_on * 0.9
    write_ogg("pomi_retreat", lowpass(cut + swirl + wind + snap, 3900), peak=0.86)


def gen_false_world_enter():
    """假世降临: spatial paper-rip shear -> deep hollow causally-isolated resonance."""
    dur = 1.25
    t = np.linspace(0.0, dur, int(SR * dur), endpoint=False)
    rng = np.random.default_rng(55)
    noise = rng.standard_normal(len(t))
    # Horizontal ink-rip transient (0..0.18s)
    rip = bandpass(noise, 320, 2800) * np.exp(-((t - 0.09) / 0.065) ** 2) * 0.95
    # Deep sub-bass gravity drop (120Hz -> 32Hz)
    sub_f = 120.0 * np.exp(-t * 5.2) + 32.0
    sub = np.sin(2.0 * np.pi * np.cumsum(sub_f) / SR) * np.exp(-t * 2.2) * 1.05
    # Ethereal emerald-flame shimmer chord (minor-second/fifth eerie calm)
    shimmer = (np.sin(2.0 * np.pi * 246.94 * t) * 0.25 + np.sin(2.0 * np.pi * 369.99 * t) * 0.18
               + np.sin(2.0 * np.pi * 493.88 * t) * 0.10) * np.exp(-t * 2.4) * np.minimum(1.0, t / 0.12)
    write_ogg("false_world_enter", lowpass(rip + sub + shimmer, 3800), peak=0.88)


def gen_prefetch_extract():
    """预取未来 · 因果兑现: reverse time-snap -> ink-slice shear -> deep synchronized causal detonation."""
    dur = 1.35
    t = np.linspace(0.0, dur, int(SR * dur), endpoint=False)
    rng = np.random.default_rng(66)
    noise = rng.standard_normal(len(t))
    # 0..0.12s tight reverse-suck
    pre = bandpass(noise, 240, 2200) * np.exp(-((t - 0.08) / 0.04) ** 2) * 0.55
    dt = np.maximum(0.0, t - 0.11)
    on = (t >= 0.11).astype(np.float64)
    # 3 layered ink-slice cracks + thunderous sub-bass causal impact
    crack = bandpass(noise, 450, 3400) * (
        np.exp(-dt * 18.0) + 0.7 * np.exp(-np.maximum(0.0, dt - 0.045) * 18.0) * (dt >= 0.045)
        + 0.55 * np.exp(-np.maximum(0.0, dt - 0.09) * 16.0) * (dt >= 0.09)
    ) * on * 0.95
    drop_f = 150.0 * np.exp(-dt * 6.5) + 28.0
    drop = np.sin(2.0 * np.pi * np.cumsum(drop_f * on) / SR) * np.exp(-dt * 2.4) * on * 1.25
    after_hum = np.sin(2.0 * np.pi * 185.0 * dt) * np.exp(-dt * 3.5) * on * 0.22
    write_ogg("prefetch_extract", lowpass(pre + crack + drop + after_hum, 4100), peak=0.90)


if __name__ == "__main__":
    gen_pomi_slash()
    gen_pomi_volley()
    gen_pomi_lance()
    gen_pomi_retreat()
    gen_false_world_enter()
    gen_prefetch_extract()
    print("ALL 6 FALSE-WORLD / PO-MI SOUNDS GENERATED.")
