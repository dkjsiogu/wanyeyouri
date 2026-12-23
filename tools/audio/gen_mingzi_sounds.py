#!/usr/bin/env python3
"""Procedural cinema-grade 44100 Hz Mono OGG sound generator for 常世明子 & 三真明子剑."""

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


def gen_mingzi_manifest():
    """常世明子法树展开: warm wood-fire ignition -> deep Taoist bronze resonance -> crisp spirit-flame bloom."""
    dur = 1.35
    t = np.linspace(0.0, dur, int(SR * dur), endpoint=False)
    rng = np.random.default_rng(131)
    noise = rng.standard_normal(len(t))

    wood_crack = bandpass(noise, 240, 1900) * np.exp(-t * 7.5) * 0.75
    flame_swell = bandpass(noise, 140, 1100) * np.sin(np.pi * np.clip(t / dur, 0.0, 1.0)) ** 0.7 * 0.65
    # Deep resonant fifth chord (D2 73.4Hz + A2 110Hz + D3 146.8Hz + F#3 185Hz)
    chord = (
        np.sin(2.0 * np.pi * 73.42 * t) * 0.85
        + np.sin(2.0 * np.pi * 110.00 * t) * 0.55
        + np.sin(2.0 * np.pi * 146.83 * t) * 0.35
        + np.sin(2.0 * np.pi * 220.00 * t) * 0.22
    ) * np.exp(-t * 2.1) * np.minimum(1.0, t / 0.08)
    sub = np.sin(2.0 * np.pi * np.cumsum(115.0 * np.exp(-t * 6.0) + 36.0) / SR) * np.exp(-t * 3.0) * 0.9
    write_ogg("mingzi_manifest", lowpass(wood_crack + flame_swell + chord + sub, 3600), peak=0.88)


def gen_mingzi_project():
    """燃枝借法 · 时间线法宝投射: crisp jade-seal lock -> timeline ripple whoosh -> warm golden empowerment hum."""
    dur = 0.95
    t = np.linspace(0.0, dur, int(SR * dur), endpoint=False)
    rng = np.random.default_rng(260)
    noise = rng.standard_normal(len(t))

    seal = np.sin(2.0 * np.pi * np.cumsum(420.0 * np.exp(-t * 12.0) + 165.0) / SR) * np.exp(-t * 8.0) * 0.85
    whoosh = bandpass(noise, 320, 2400) * np.exp(-((t - 0.16) / 0.11) ** 2) * 0.80
    dt = np.maximum(0.0, t - 0.18)
    on = (t >= 0.18).astype(np.float64)
    hum = (np.sin(2.0 * np.pi * 196.0 * dt) * 0.45 + np.sin(2.0 * np.pi * 293.66 * dt) * 0.32) * np.exp(-dt * 3.4) * on
    write_ogg("mingzi_project", lowpass(seal + whoosh + hum, 3500), peak=0.86)


def gen_mingzi_doonail_fall():
    """三真明子剑 · 跨三千年门钉贯杀: 90ms heaven vacuum -> sky-splitting thunderous descent -> monumental monolith earth-pin!"""
    dur = 1.85
    t = np.linspace(0.0, dur, int(SR * dur), endpoint=False)
    rng = np.random.default_rng(301)
    noise = rng.standard_normal(len(t))

    # 0..0.14s vacuum sky intake
    intake = bandpass(noise, 220, 1600) * np.exp(-((t - 0.08) / 0.045) ** 2) * 0.55
    # 0.14..0.38s supersonic colossal blade descent whistle-roar
    desc_f = 680.0 * np.exp(-np.maximum(0.0, t - 0.12) * 5.5) + 75.0
    descent = np.sin(2.0 * np.pi * np.cumsum(desc_f) / SR) * np.exp(-((t - 0.24) / 0.12) ** 2) * 0.65

    # 0.32s colossal door-nail earth impact + causal lightning crack!
    dt = np.maximum(0.0, t - 0.30)
    on = (t >= 0.30).astype(np.float64)
    impact_f = 155.0 * np.exp(-dt * 8.0) + 24.0
    sub_boom = np.sin(2.0 * np.pi * np.cumsum(impact_f * on) / SR) * np.exp(-dt * 1.95) * on * 1.45
    thunder_crack = bandpass(noise, 420, 3400) * np.exp(-dt * 11.0) * on * 1.05
    earth_rumble = lowpass(noise, 240) * np.exp(-dt * 1.65) * on * 1.10
    monolith_ring = (np.sin(2.0 * np.pi * 130.81 * dt) * 0.30 + np.sin(2.0 * np.pi * 196.00 * dt) * 0.18) * np.exp(-dt * 2.3) * on
    write_ogg("mingzi_doornail", lowpass(intake + descent + sub_boom + thunder_crack + earth_rumble + monolith_ring, 3800), peak=0.92)


if __name__ == "__main__":
    gen_mingzi_manifest()
    gen_mingzi_project()
    gen_mingzi_doonail_fall()
    print("ALL 3 CHANG SHI MING ZI SOUNDS GENERATED.")
