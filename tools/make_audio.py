#!/usr/bin/env python3
"""
Synthesizes every sound in the mod from scratch (numpy) and encodes it to .ogg (ffmpeg + libvorbis).
Positional sounds are mono (Minecraft only attenuates mono sounds). The boss theme is a stereo industrial-metal loop:
drop-tuned distorted power chords, double-kick drums, snare, and clanking copper percussion.

    python3 tools/make_audio.py
"""
import os
import subprocess
import tempfile
import wave

import numpy as np

SR = 44100
OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "trialsreforged", "sounds")
rng = np.random.default_rng(11)


def t(d):
    return np.arange(int(SR * d)) / SR


def env(n, a=0.005, r=0.2, shape=3.0):
    x = np.ones(n)
    na = max(1, int(a * SR))
    x[:na] = np.linspace(0, 1, na)
    tail = np.linspace(0, 1, n - na)
    x[na:] *= np.exp(-shape * tail / max(r, 1e-3) * (n / SR) / 1.0) if r else 1
    return x


def noise(d):
    return rng.standard_normal(int(SR * d))


def lowpass(x, cutoff):
    a = np.exp(-2 * np.pi * cutoff / SR)
    y = np.zeros_like(x)
    acc = 0.0
    for i in range(len(x)):
        acc = (1 - a) * x[i] + a * acc
        y[i] = acc
    return y


def lp_fast(x, cutoff):
    # one-pole low pass via cumulative filtering in blocks (fast enough for our lengths)
    from scipy.signal import lfilter  # type: ignore
    a = np.exp(-2 * np.pi * cutoff / SR)
    return lfilter([1 - a], [1, -a], x)


try:
    import scipy  # noqa
    LP = lp_fast
except ImportError:
    LP = lowpass


def hp(x, cutoff):
    return x - LP(x, cutoff)


def sweep(f0, f1, d, kind="sine"):
    f = np.geomspace(f0, f1, int(SR * d))
    ph = 2 * np.pi * np.cumsum(f) / SR
    if kind == "saw":
        return 2 * ((ph / (2 * np.pi)) % 1) - 1
    if kind == "square":
        return np.sign(np.sin(ph))
    return np.sin(ph)


def metal_hit(d, freqs=(523, 1187, 1840, 2690, 3511), decay=4.0):
    tt = t(d)
    s = sum(np.sin(2 * np.pi * f * tt + rng.random() * 6) * np.exp(-decay * tt * (1 + i * 0.4)) / (i + 1) for i, f in enumerate(freqs))
    s += noise(d) * np.exp(-40 * tt) * 0.4
    return s


def boom(d, f0=90, f1=30):
    tt = t(d)
    return sweep(f0, f1, d) * np.exp(-3 * tt) + LP(noise(d), 300) * np.exp(-5 * tt) * 2


def wind(d, f=600, wobble=0.5):
    tt = t(d)
    n = LP(noise(d), f) - LP(noise(d), f / 6)
    return n * (0.6 + wobble * np.sin(2 * np.pi * 0.7 * tt + rng.random() * 6) ** 2)


def fade(x, fi=0.01, fo=0.05):
    n = len(x)
    a, b = int(fi * SR), int(fo * SR)
    if a: x[:a] *= np.linspace(0, 1, a)
    if b: x[-b:] *= np.linspace(1, 0, b)
    return x


def norm(x, peak=0.9):
    m = np.max(np.abs(x)) or 1
    return x / m * peak


def save(rel, x, stereo=False, q=5):
    path = os.path.join(OUT, rel + ".ogg")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    x = norm(fade(np.array(x, dtype=np.float64)))
    data = (x * 32767).astype(np.int16)
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tmp:
        with wave.open(tmp.name, "wb") as w:
            w.setnchannels(2 if stereo else 1)
            w.setsampwidth(2)
            w.setframerate(SR)
            w.writeframes(data.tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", tmp.name, "-c:a", "libvorbis", "-q:a", str(q), path], check=True)
        os.unlink(tmp.name)


def mix(*parts):
    n = max(len(p) for p in parts)
    out = np.zeros(n)
    for p in parts:
        out[:len(p)] += p
    return out


def delay(x, secs):
    return np.concatenate([np.zeros(int(secs * SR)), x])


# ============================================================================== Trial Sovereign
E = "entity/trial_sovereign/"
save(E + "awaken", mix(boom(2.5, 70, 25) * 1.5, wind(3.0, 500) * np.linspace(0, 1, int(SR * 3.0)), delay(metal_hit(1.5, (180, 260, 410, 655), 2.5), 1.6)))
save(E + "ambient", mix(LP(sweep(55, 60, 2.0, "saw"), 400) * 0.6, wind(2.0, 400, 0.8) * 0.5, delay(metal_hit(0.6, (900, 1430), 6) * 0.2, 1.2)))
save(E + "hurt", mix(metal_hit(0.5, (700, 1100, 1650, 2400), 7), LP(noise(0.3), 1200) * np.exp(-20 * t(0.3))))
save(E + "clank", metal_hit(0.45, (1250, 1980, 2870, 4100), 9))
save(E + "death", mix(boom(4.0, 60, 20) * 1.5, wind(4.0, 900) * np.linspace(1, 0, int(SR * 4.0)), metal_hit(3.0, (150, 233, 377, 610, 987), 1.0)))
save(E + "slam_tell", mix(sweep(80, 160, 1.0, "saw") * 0.4 * np.linspace(0, 1, SR), metal_hit(1.0, (300, 470), 1.5) * 0.5))
save(E + "slam", mix(boom(1.2, 110, 35) * 2, metal_hit(0.8, (200, 340, 520), 5)))
save(E + "volley_tell", mix(wind(1.0, 1500) * np.linspace(0, 1, SR), sweep(300, 900, 1.0) * 0.2))
save(E + "gust", mix(wind(0.5, 2500, 0.2) * np.exp(-4 * t(0.5)), sweep(900, 300, 0.5) * 0.15 * np.exp(-6 * t(0.5))))
save(E + "summon", mix(wind(2.0, 1200) * np.sin(np.linspace(0, np.pi, 2 * SR)), sweep(200, 800, 2.0, "square") * 0.08))
save(E + "vortex_tell", mix(wind(1.8, 800, 1.0) * np.linspace(0.2, 1.4, int(1.8 * SR)), sweep(60, 240, 1.8, "saw") * 0.25 * np.linspace(0, 1, int(1.8 * SR))))
save(E + "vortex_burst", mix(boom(1.0, 140, 40), wind(1.0, 3000, 0.1) * np.exp(-5 * t(1.0)) * 2))
save(E + "rods_tell", mix(np.sign(np.sin(2 * np.pi * 60 * t(2.2))) * 0.15 * (rng.random(int(2.2 * SR)) > 0.6), hp(noise(2.2), 3000) * 0.3 * np.linspace(0.2, 1, int(2.2 * SR))))
save(E + "zap", mix(hp(noise(0.8), 1500) * np.exp(-6 * t(0.8)) * 1.5, boom(0.8, 200, 50)))
save(E + "stun", mix(metal_hit(1.5, (400, 640, 1010, 1600), 2.0), sweep(800, 200, 1.5, "square") * 0.1 * np.exp(-2 * t(1.5))))
save(E + "phase", mix(boom(2.5, 50, 30) * 1.5, metal_hit(2.5, (110, 220, 330, 450), 1.2), wind(2.5, 600) * 0.4))
save(E + "enrage", mix(LP(sweep(70, 45, 2.0, "saw") * (1 + 0.5 * np.sin(2 * np.pi * 9 * t(2.0))), 900) * 1.2, wind(2.0, 2000) * 0.5, boom(2.0, 80, 30)))
save(E + "smash_tell", mix(sweep(120, 600, 0.9, "saw") * 0.3, wind(0.9, 1800) * np.linspace(0, 1, int(0.9 * SR))))
save(E + "smash", mix(boom(1.6, 120, 25) * 2.2, metal_hit(1.0, (160, 250, 400), 3), LP(noise(1.6), 900) * np.exp(-3 * t(1.6))))
save(E + "steam", mix(hp(noise(1.4), 2500) * np.exp(-2.2 * t(1.4)) * np.minimum(1, t(1.4) * 30), LP(noise(1.4), 600) * 0.3 * np.exp(-3 * t(1.4)), metal_hit(0.3, (1800, 2600), 20) * 0.3))
save(E + "collapse", mix(*[delay(LP(noise(0.4), 500) * np.exp(-8 * t(0.4)), i * 0.11 + rng.random() * 0.05) for i in range(18)], boom(2.5, 60, 30)))

# new for the war mech
save(E + "step", mix(boom(0.7, 70, 30) * 1.6, metal_hit(0.5, (180, 290, 470), 7) * 0.6, LP(noise(0.3), 700) * np.exp(-14 * t(0.3)) * 0.5))
save(E + "roar", mix(LP(sweep(90, 55, 2.4, "saw") * (1 + 0.6 * np.sin(2 * np.pi * 13 * t(2.4))), 1100) * 1.1,
                     *[delay(metal_hit(0.25, (900 + 140 * i, 1500 + 90 * i), 14) * 0.35, i * 0.09) for i in range(20)],
                     hp(noise(2.4), 2500) * 0.35 * np.exp(-1.2 * t(2.4)), boom(2.0, 60, 30)))
save(E + "vent", mix(hp(noise(1.2), 2000) * np.minimum(1, t(1.2) * 40) * np.exp(-1.8 * t(1.2)) * 1.3, metal_hit(0.4, (520, 830), 9) * 0.5))
save(E + "rush_tell", mix(sweep(60, 140, 0.9, "saw") * 0.5 * np.linspace(0.2, 1, int(0.9 * SR)), hp(noise(0.9), 2200) * 0.6 * np.linspace(0, 1, int(0.9 * SR))))
save(E + "rush", mix(*[delay(boom(0.35, 90, 40), i * 0.16) for i in range(6)], hp(noise(1.1), 1800) * 0.5 * np.exp(-1.5 * t(1.1))))
D = "entity/clockwork_drone/"
save(D + "buzz", mix(LP(sweep(310, 330, 0.8, "square"), 1800) * 0.25 * (0.6 + 0.4 * np.sin(2 * np.pi * 30 * t(0.8))), metal_hit(0.2, (2400, 3100), 25) * 0.2))
save(D + "charge", mix(sweep(300, 1200, 0.6, "square") * 0.18, metal_hit(0.3, (1800, 2700), 12) * 0.3))
save(D + "death", mix(*[delay(metal_hit(0.3, (1400 + 200 * i, 2300), 16) * 0.5, i * 0.05) for i in range(6)], LP(noise(0.5), 1500) * np.exp(-8 * t(0.5))))
save("block/steam_vent/hiss", mix(hp(noise(2.0), 2600) * np.minimum(1, t(2.0) * 8) * np.exp(-0.9 * t(2.0)), LP(noise(2.0), 400) * 0.25))
save("item/resonance_compass/tick", mix(metal_hit(0.12, (2600, 3900), 40), np.sin(2 * np.pi * 1320 * t(0.12)) * np.exp(-40 * t(0.12)) * 0.4))

# ============================================================================== chamber
B = "block/"
save(B + "chamber/ambient", mix(LP(sweep(48, 50, 4.0), 200) * 0.7, wind(4.0, 300, 0.9) * 0.6, delay(metal_hit(1.0, (620, 990), 3) * 0.15, 2.2)))
save(B + "wing_core/wave_start", mix(metal_hit(1.6, (330, 440, 660), 1.8), boom(1.0, 90, 40)))
save(B + "wing_core/wave_clear", mix(metal_hit(1.2, (523, 659, 784), 2.0), delay(metal_hit(1.2, (659, 784, 1046), 2.0), 0.18)))
save(B + "wing_core/wing_clear", mix(*[delay(metal_hit(1.6, (f, f * 1.5, f * 2), 1.6), i * 0.16) for i, f in enumerate((392, 494, 587, 784))]))
save(B + "puzzle/solved", mix(*[delay(metal_hit(1.0, (f, f * 2.01), 2.5), i * 0.12) for i, f in enumerate((523, 659, 784, 1046))]))
save(B + "puzzle/wrong", mix(LP(sweep(220, 110, 0.6, "square"), 1500) * 0.6, metal_hit(0.6, (180, 260), 6)))
save(B + "puzzle/click", metal_hit(0.15, (2100, 3300), 30))
save(B + "trial_gate/move", mix(*[delay(metal_hit(0.2, (300 + 30 * i, 760), 18) * 0.5, i * 0.07) for i in range(14)], LP(noise(1.1), 400) * 0.4))
save(B + "brittle_tuff/crumble", mix(*[delay(LP(noise(0.15), 2500) * np.exp(-25 * t(0.15)), rng.random() * 0.5) for _ in range(10)]))
save(B + "rust/tick", mix(hp(noise(0.5), 4000) * np.exp(-6 * t(0.5)) * 0.6, metal_hit(0.4, (1500, 2210), 10) * 0.5))
save(B + "wind_vent/blow", wind(2.0, 1100, 0.6))
save(B + "ambush/trigger", mix(metal_hit(1.0, (233, 277, 349), 2.0), boom(0.8, 100, 50), delay(hp(noise(0.5), 2000) * np.exp(-6 * t(0.5)), 0.05)))
save(B + "secret/found", mix(*[delay(np.sin(2 * np.pi * f * t(1.2)) * np.exp(-3 * t(1.2)), i * 0.09) for i, f in enumerate((784, 988, 1175, 1568))]))


# ============================================================================== music: industrial metal, ~2:20 loop at 140 bpm
def music():
    bpm = 140
    beat = 60 / bpm
    bars = 80
    total = int(bars * 4 * beat * SR)
    L = np.zeros(total)
    R = np.zeros(total)

    def place(buf, x, at):
        i = int(at * SR)
        if i >= len(buf): return
        n = min(len(x), len(buf) - i)
        buf[i:i + n] += x[:n]

    def kick():
        d = 0.35
        tt = t(d)
        return sweep(150, 45, d) * np.exp(-9 * tt) * 1.2 + hp(noise(d), 3000) * np.exp(-80 * tt) * 0.3

    def snare():
        d = 0.3
        tt = t(d)
        return LP(noise(d), 6000) * np.exp(-14 * tt) * 0.8 + np.sin(2 * np.pi * 190 * tt) * np.exp(-20 * tt) * 0.5

    def hat():
        d = 0.06
        return hp(noise(d), 7000) * np.exp(-60 * t(d)) * 0.25

    def clank():
        return metal_hit(0.5, (480 * rng.uniform(0.9, 1.1), 1270, 2010), 7) * 0.35

    def guitar(root_hz, dur, palm=False):
        tt = t(dur)
        sig = sum(np.sign(np.sin(2 * np.pi * root_hz * m * tt + rng.random())) * a for m, a in ((1, 1), (1.5, 0.8), (2, 0.6), (1.003, 0.7)))
        sig = np.tanh(sig * 3)
        sig = LP(sig, 1800 if not palm else 900)
        e = np.exp(-(9 if palm else 1.2) * tt)
        return sig * e * (0.9 if palm else 0.75)

    def bass(hz, dur):
        tt = t(dur)
        return np.tanh(np.sin(2 * np.pi * hz * tt) * 2 + 0.5 * np.sin(4 * np.pi * hz * tt)) * np.exp(-2 * tt) * 0.6

    # drop-C power-chord riff (Hz): C2, C2, Eb2, F2, Gb2, F2, Eb2, Bb1
    C, Eb, F, Gb, Bb, Ab = 65.4, 77.8, 87.3, 92.5, 58.3, 103.8
    riff_a = [C, C, C, Eb, C, C, F, Gb]
    riff_b = [C, C, Ab, Gb, F, Eb, F, Bb]
    for bar in range(bars):
        t0 = bar * 4 * beat
        section = bar // 8  # 10 sections of 8 bars
        intro = section == 0
        breakdown = section in (5,)
        heavy = not intro
        # drums
        for s in range(16):  # 16th notes
            at = t0 + s * beat / 4
            if intro:
                if s % 8 == 0: place(L, kick(), at); place(R, kick(), at)
                if s % 4 == 2: c = clank(); place(L, c * 1.2, at); place(R, c * 0.6, at)
                continue
            if breakdown:
                if s in (0, 6, 8, 11): place(L, kick(), at); place(R, kick(), at)
                if s in (4, 12): place(L, snare(), at); place(R, snare(), at)
            else:
                if s % 2 == 0 or (section % 2 == 1 and s % 1 == 0):  # double-kick gallop in odd sections
                    place(L, kick() * 0.9, at); place(R, kick() * 0.9, at)
                if s in (4, 12): place(L, snare(), at); place(R, snare(), at)
                if s % 2 == 0: place(L, hat() * 0.7, at); place(R, hat(), at)
            if s % 8 == 7 and rng.random() < 0.5:
                c = clank(); place(L, c * 0.5, at); place(R, c * 1.1, at)
        if not heavy:
            # intro: filtered drone + wind
            d = wind(4 * beat, 500) * 0.5
            place(L, d, t0); place(R, d * 0.8, t0)
            place(L, LP(sweep(65.4, 65.4, 4 * beat, "saw"), 300 + bar * 40) * 0.4, t0)
            place(R, LP(sweep(65.5, 65.5, 4 * beat, "saw"), 300 + bar * 40) * 0.4, t0)
            continue
        riff = riff_a if section % 2 == 0 else riff_b
        for k, hz in enumerate(riff):
            at = t0 + k * beat / 2
            palm = (k % 4) in (1, 2) and not breakdown
            g1 = guitar(hz, beat / 2 if not breakdown else beat, palm)
            g2 = guitar(hz * 1.002, beat / 2 if not breakdown else beat, palm)
            place(L, g1, at); place(R, g2, at)
            place(L, bass(hz / 2, beat / 2) * 0.8, at); place(R, bass(hz / 2, beat / 2) * 0.8, at)
        if section in (3, 4, 7, 8):  # lead: a high, eerie copper-bell melody on top
            mel = [523, 622, 698, 622, 523, 466, 415, 466]
            for k, hz in enumerate(mel):
                if (bar + k) % 2 == 0:
                    b = metal_hit(beat, (hz, hz * 2.0, hz * 3.01), 2.5) * 0.35
                    place(L, b * 0.7, t0 + k * beat / 2); place(R, b, t0 + k * beat / 2)
    # gentle limiter
    L, R = np.tanh(L * 0.9), np.tanh(R * 0.9)
    st = np.empty(total * 2)
    st[0::2], st[1::2] = L, R
    return st


save("music/trial_sovereign", music(), stereo=True, q=4)
print("audio written")
