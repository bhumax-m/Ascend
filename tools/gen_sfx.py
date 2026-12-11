"""
Synthesizes Ascend's original sound effects into app/src/main/res/raw/.

    python tools/gen_sfx.py                 # everything
    python tools/gen_sfx.py <out_dir> name  # only the listed sounds

Every sound is generated from scratch, so there are no licensing concerns. They share one
palette so the app sounds like a single "System":
  * everything is tuned to D major pentatonic (D E F# A B),
  * melodic sounds use glassy FM "crystal" bells,
  * big moments add sub-bass impacts, noise risers and a long digital-hall reverb,
  * small UI sounds have 2-3 variants that the app picks between at random.

To use your own sounds instead, drop files with the same names (e.g. sfx_level_up.ogg)
into res/raw and delete the .wav versions.
"""
import os
import sys
import wave

import numpy as np

SR = 44100
rng = np.random.default_rng(7)
OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(
    os.path.dirname(__file__), "..", "app", "src", "main", "res", "raw")

# v2 "Shadow Monarch" palette: D minor pentatonic (D F G A C). The melodies are written with the
# old major names; each name is remapped one step into the darker scale (E->F, F#->G, B->C).
_MIDI = {"D": 2, "F": 5, "G": 7, "A": 9, "C": 12}
_REMAP = {"D": "D", "E": "F", "F#": "G", "A": "A", "B": "C"}


def _hz(name):
    pitch, octave = name[:-1], int(name[-1])
    m = 12 * (octave + 1) + _MIDI[_REMAP[pitch]]
    return 440.0 * 2 ** ((m - 69) / 12)


NOTE = {nm: _hz(nm) for nm in [
    "A1", "D2", "A2", "D3", "A3",
    "D4", "E4", "F#4", "A4", "B4",
    "D5", "E5", "F#5", "A5", "B5",
    "D6", "E6", "F#6", "A6", "B6",
    "D7", "E7", "F#7", "A7",
]}
PENTA_HIGH = ["D6", "E6", "F#6", "A6", "B6", "D7", "E7", "F#7", "A7"]


def N(name):
    return NOTE[name]


# ---------------------------------------------------------------- primitives
def n(d):
    return int(round(SR * d))


def tt(d):
    return np.arange(n(d)) / SR


def _phase(f, d):
    if np.isscalar(f):
        return f * tt(d)
    return np.cumsum(f) / SR


def sine(f, d):
    return np.sin(2 * np.pi * _phase(f, d))


def saw(f, d):
    return 2 * (_phase(f, d) % 1.0) - 1


def square(f, d, duty=0.5):
    return np.where(_phase(f, d) % 1.0 < duty, 1.0, -1.0)


def noise(d):
    return rng.uniform(-1, 1, n(d))


def sweep(f0, f1, d, curve="exp"):
    x = np.linspace(0, 1, n(d))
    if curve == "exp":
        return f0 * (f1 / f0) ** x
    return f0 + (f1 - f0) * x


def decay(d, k):
    return np.exp(-k * tt(d))


def attack_decay(d, a, k):
    t = tt(d)
    env = np.exp(-k * np.maximum(t - a, 0))
    if a > 0:
        env[t < a] = t[t < a] / a
    return env


def swell(d, power=2.0):
    return np.linspace(0, 1, n(d)) ** power


def lp(x, fc):
    """One-pole low-pass; fc may be a scalar or a per-sample array."""
    fc = np.broadcast_to(np.asarray(fc, dtype=float), x.shape)
    a = 1 - np.exp(-2 * np.pi * fc / SR)
    y = np.empty_like(x)
    acc = 0.0
    for i in range(len(x)):
        acc += a[i] * (x[i] - acc)
        y[i] = acc
    return y


def hp(x, fc):
    return x - lp(x, fc)


def fit(x, d):
    """Pad or trim to exactly d seconds."""
    m = n(d)
    return x[:m] if len(x) >= m else np.concatenate([x, np.zeros(m - len(x))])


def canvas(d):
    return np.zeros(n(d))


def place(buf, x, at, gain=1.0):
    i = n(at)
    if i >= len(buf):
        return
    end = min(len(buf), i + len(x))
    buf[i:end] += gain * x[:end - i]


def reverb(x, wet=0.3, size=1.0, tail=1.0, bright=5000):
    y = np.concatenate([x, np.zeros(n(tail))])
    dry = y.copy()
    rev = np.zeros_like(y)
    for ms, g in [(29.7, .78), (37.1, .76), (41.1, .74), (43.7, .72), (53.3, .7), (61.9, .68)]:
        dl = n(ms * size / 1000)
        gain, k = g, 1
        while gain > 0.01 and dl * k < len(y):
            rev[dl * k:] += dry[:-dl * k] * gain
            gain *= g
            k += 1
    rev = lp(rev, bright) / 6
    return dry * (1 - wet * .5) + rev * wet


# ---------------------------------------------------------------- System timbres
def crystal(f, d, k=4.0, index=1.6, ratio=2.0):
    """v2 voice: a darker 'shadow glass' bell. Harmonic FM (warmer than v1's glassy 3.5 ratio),
    a sub-octave body and a slow detuned shimmer that gives it a hologram wobble."""
    t = tt(d)
    I = index * np.exp(-9 * t)
    body = np.sin(2 * np.pi * f * t + I * np.sin(2 * np.pi * f * ratio * t))
    under = .35 * np.sin(np.pi * f * t) * np.exp(-k * .7 * t)
    shimmer = .22 * np.sin(2 * np.pi * f * 1.501 * t + .6 * np.sin(2 * np.pi * 5.5 * t)) * np.exp(-k * 1.5 * t)
    return (body + under + shimmer) * np.exp(-k * t) * attack_decay(d, .003, 0)


def bell(f, d, k=4.0, bright=1.0):
    """Inharmonic bell partials, higher ones decaying faster."""
    out = np.zeros(n(d))
    for ratio, amp, kk in [(1, 1, 1), (2.0, .5 * bright, 1.6), (2.76, .35 * bright, 2.2),
                           (5.4, .2 * bright, 3.5), (8.93, .1 * bright, 5)]:
        out += amp * sine(f * ratio, d) * decay(d, k * kk)
    return out * attack_decay(d, 0.002, 0)


def metal(f, d, k=2.5, slide=1.0):
    """Struck/drawn blade: inharmonic partials with beating."""
    out = np.zeros(n(d))
    fs = sweep(f, f * slide, d) if slide != 1.0 else None
    for i, (ratio, amp) in enumerate([(1, 1), (2.32, .7), (4.25, .5), (6.63, .35), (9.38, .2)]):
        for det in (1.0, 1.003):
            freq = fs * ratio * det if fs is not None else f * ratio * det
            out += amp * .5 * sine(freq, d) * decay(d, k * (1 + i * .6))
    return out * attack_decay(d, .001, 0)


def sub_whomp(d=.2, f0=200, f1=80, k=16):
    return sine(sweep(f0, f1, d), d) * decay(d, k)


def impact(d=0.8, f0=110, f1=38, k=4.5, crack=0.5):
    body = sine(sweep(f0, f1, d), d) * decay(d, k)
    hit = lp(noise(d), 2500) * decay(d, 30) * crack
    return np.tanh(1.6 * (body + hit))


def riser(d, f0=250, f1=2000, nf0=300, nf1=9000):
    s = sine(sweep(f0, f1, d), d) * .25
    ns = lp(noise(d), sweep(nf0, nf1, d)) * .8
    return (s + ns) * swell(d, 2.2)


def air(d, fc=6000, k=6):
    return hp(noise(d), fc) * decay(d, k)


def pad(freqs, d, cutoff=2200, attack=.04, k=0.9, detune=1.004, vibrato=0.0):
    out = np.zeros(n(d))
    vib = 1 + vibrato * sine(5.2, d) if vibrato else 1.0
    for f in freqs:
        out += saw(f * vib, d) + saw(f * detune * vib, d)
    out = lp(out / (2 * len(freqs)), cutoff)
    return out * attack_decay(d, attack, k)


def arp(buf, notes, at, step, d=.9, k=4.5, gain=.5, voice=crystal):
    for i, nm in enumerate(notes):
        place(buf, voice(N(nm), d, k), at + i * step, gain)


def glitch_burst(d):
    x = np.zeros(n(d))
    i = 0
    while i < len(x):
        L = int(rng.integers(n(.004), n(.015)))
        f = rng.uniform(200, 3000)
        seg = x[i:i + L]
        seg[:] = np.where((f * np.arange(len(seg)) / SR) % 1.0 < .5, 1.0, -1.0) * rng.uniform(.3, 1)
        i += L
    hold = 6
    return np.repeat(x[::hold], hold)[:len(x)]


def write(name, x, peak=0.89):
    x = np.asarray(x, dtype=float)
    fade = min(len(x), n(0.015))
    x[-fade:] *= np.linspace(1, 0, fade)
    x = x / (np.max(np.abs(x)) + 1e-9) * peak
    pcm = (x * 32767).astype(np.int16)
    path = os.path.join(OUT, name + ".wav")
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(pcm.tobytes())
    print(f"{name:26s} {len(x) / SR:4.2f}s")


# ================================================================ UI
def click(v):
    f = [N("D7"), N("A6"), N("E7")][v]
    d = .07
    x = crystal(f, d, 60, index=1.2) * .8 + sine(sweep(f * 1.1, f * .7, d), d) * decay(d, 90) * .4
    x[:n(.002)] += noise(.002) * .3
    return reverb(x, .12, .5, .12)


def type_tick(v):
    d = .025
    f = [3200, 2800, 3600][v]
    return hp(noise(d), 3000) * decay(d, 300) * .6 + sine(f, d) * decay(d, 250) * .4


def whoosh(v):
    d = [.42, .5, .36][v]
    bump = np.sin(np.pi * np.linspace(0, 1, n(d)) ** [1, .7, 1.4][v]) ** 2
    lo, hi = [(400, 4500), (250, 3500), (700, 6000)][v]
    x = lp(noise(d), lo + hi * bump) * bump
    b = canvas(d + .4)
    place(b, x, 0)
    place(b, crystal(N(["A6", "F#6", "B6"][v]), .4, 9, 1.0), d * .55, .08)
    return b


def toggle_on():
    b = canvas(.45)
    place(b, crystal(N("D6"), .3, 14), 0, .7)
    place(b, crystal(N("A6"), .4, 10), .07, .8)
    return reverb(b, .2, .7, .3)


def toggle_off():
    b = canvas(.45)
    place(b, crystal(N("A5"), .3, 14), 0, .6)
    place(b, crystal(N("D5"), .4, 12), .07, .5)
    return lp(reverb(b, .2, .7, .3), 3500)


def system_open(v):
    b = canvas(1.1)
    seq = [["D6", "A6"], ["E6", "B6", "E7"], ["A5", "D6", "F#6"]][v]
    arp(b, seq, 0, .085, .9, 4.5, .7)
    place(b, sub_whomp(.18, 210, 90, 18), 0, .45)
    place(b, air(.6, 6500, 9), .04, .08)
    return reverb(b, .38, 1.2, .7)


def panel_close():
    b = canvas(.6)
    arp(b, ["A6", "D6"], 0, .06, .4, 9, .5)
    place(b, sub_whomp(.12, 160, 90, 25), 0, .25)
    return reverb(b, .2, .8, .3)


def deny():
    d = .28
    x = lp(square(N("D3"), d) + square(N("D3") * 1.06, d), 1400) * attack_decay(d, .005, 8)
    b = canvas(d + .1)
    place(b, x, 0)
    place(b, glitch_burst(.05), .02, .25)
    return b


def select():
    b = canvas(1.0)
    run = ["A6", "B6", "D7", "E7", "F#7", "A7"]
    arp(b, run, 0, .035, .5, 8, .35)
    place(b, air(.5, 7000, 7), 0, .1)
    return reverb(b, .3, 1.0, .5)


# ================================================================ game
def gate_open():
    b = canvas(1.8)
    d = 1.2
    place(b, lp(noise(d), sweep(300, 7000, d)) * swell(d, 1.5) * .5, 0)
    place(b, pad([N("D3"), N("A3"), N("D4")], 1.6, 900, .5, 1.2), 0, .6)
    for i, nm in enumerate(["D6", "F#6", "A6", "D7", "E7"]):
        place(b, crystal(N(nm), 1.0, 3.5), .25 + i * .14, .35)
    place(b, sub_whomp(.4, 120, 50, 7), 1.0, .7)
    return reverb(b, .45, 1.4, .9)


def seal():
    b = canvas(1.4)
    d = .8
    place(b, lp(noise(d), sweep(6000, 300, d)) * (1 - swell(d, .6)) * .5, 0)
    place(b, sine(sweep(N("A5"), N("D4"), d), d) * decay(d, 3) * .3, 0)
    place(b, impact(.6, 90, 40, 7, .4), .65, .8)
    place(b, crystal(N("D5"), .6, 6), .66, .3)
    return lp(reverb(b, .35, 1.2, .6), 4000)


def shing():
    b = canvas(.9)
    d = .8
    place(b, metal(1650, d, 3.2, slide=1.12), 0, .6)
    burst = hp(noise(d), sweep(2500, 9000, d)) * attack_decay(d, .005, 12)
    place(b, burst, 0, .5)
    return reverb(b, .25, .9, .4)


def quest_accept():
    b = canvas(1.4)
    place(b, shing(), 0, .7)
    arp(b, ["D6", "A6", "D7"], .12, .07, .9, 4.5, .45)
    return reverb(b, .3, 1.1, .5)


def dungeon_clear(tier):
    """tier 0 = E/D, 1 = C/B, 2 = A/S."""
    if tier == 0:
        b = canvas(2.0)
        place(b, impact(.5, 130, 55, 8, .5), 0, .7)
        arp(b, ["D6", "F#6", "A6"], .1, .1, 1.0, 4, .55)
        place(b, air(.8, 6000, 5), .3, .1)
        return reverb(b, .38, 1.1, .8)
    if tier == 1:
        b = canvas(2.8)
        place(b, impact(.7, 120, 45, 6, .7), 0, .9)
        arp(b, ["D5", "F#5", "A5", "D6"], .12, .11, .9, 4.5, .55)
        place(b, crystal(N("D6"), 1.8, 2.5), .45, .4)
        place(b, pad([N("D4"), N("F#4"), N("A4"), N("D5")], 2.2, 1800, .3, 1.2), .4, .5)
        for i in range(10):
            place(b, crystal(N(PENTA_HIGH[rng.integers(3, 9)]), .4, 9), .5 + i * .09, .12)
        return reverb(b, .42, 1.3, 1.0)
    b = canvas(3.8)
    place(b, riser(.35, 300, 1500, 400, 8000), 0, .5)
    place(b, impact(1.0, 110, 32, 3.5, 1.0), .35)
    braam = sum(saw(f, 2.4) for f in [N("D2"), N("D2") * 1.006, N("A2"), N("D3")]) / 4
    braam = np.tanh(2 * lp(braam, np.concatenate([sweep(200, 1500, .3), sweep(1500, 300, 2.4)])[:n(2.4)])) * attack_decay(2.4, .05, 1)
    place(b, braam, .35, .7)
    arp(b, ["D5", "A5", "D6", "F#6", "A6", "D7"], .45, .09, 1.4, 3, .45)
    place(b, pad([N("D4"), N("A4"), N("D5"), N("F#5"), N("A5")], 3.0, 1600, .6, .7, vibrato=.004), .6, .6)
    for i in range(14):
        place(b, crystal(N(PENTA_HIGH[rng.integers(4, 9)]), .5, 7), 1.0 + i * .08, .12)
    return reverb(b, .48, 1.6, 1.3)


def level_up():
    b = canvas(3.8)
    r = .9
    place(b, riser(r, 300, 1800, 200, 9500), 0, .9)
    place(b, impact(1.0, 115, 38, 3.5, .8), r)
    place(b, hp(noise(1.6), 2000) * decay(1.6, 3.5), r, .35)
    place(b, pad([N("D4"), N("F#4"), N("A4"), N("D5"), N("F#5"), N("A5"), N("D6")], 2.8, 2600, .04, .85), r, .9)
    arp(b, ["D6", "F#6", "A6", "D7", "F#7"], r + .05, .06, 1.2, 3.5, .4)
    for i in range(16):
        place(b, crystal(N(PENTA_HIGH[rng.integers(2, 9)]), .5, 7), r + .4 + i * .08, .1)
    return reverb(b, .45, 1.5, 1.2)


def rank_up():
    b = canvas(5.2)
    r = 1.0
    place(b, riser(r, 120, 900, 150, 6000), 0, .9)
    place(b, sine(sweep(80, 28, 1.4), 1.4) * decay(1.4, 2), r, 1.0)
    braam_d = 3.0
    braam = sum(saw(f, braam_d) for f in [N("D2"), N("D2") * 1.007, N("A2"), N("D3"), N("D3") * 1.005, N("A3")]) / 6
    cutoff = np.concatenate([sweep(180, 1400, .35), sweep(1400, 260, braam_d)])[:n(braam_d)]
    braam = np.tanh(2.2 * lp(braam, cutoff)) * attack_decay(braam_d, .06, .8)
    place(b, braam, r, .9)
    place(b, impact(1.2, 90, 30, 3, 1.0), r)
    choir = pad([N("D4"), N("F#4"), N("A4"), N("D5"), N("F#5"), N("A5")], 3.6, 1300, .5, .6, vibrato=.004)
    place(b, choir, r + .3, .7)
    arp(b, ["E7", "D7", "A6", "D7", "E7", "A7"], r + .4, .12, 1.4, 3, .3)
    return reverb(b, .5, 1.8, 1.5)


def penalty():
    b = canvas(3.0)
    seg = .25
    for i in range(10):
        f = N("A5") if i % 2 == 0 else 622.25  # deliberately off-key: a tritone-ish clash
        tone = np.tanh(2.5 * lp(square(f, seg) + .5 * square(f * 1.01, seg), 3200))
        place(b, tone * attack_decay(seg, .005, 1.5), i * seg, .5)
    gate = (np.sin(2 * np.pi * 4 * tt(3.0)) > 0).astype(float)
    place(b, lp(saw(N("D2") * .75, 3.0), 400) * gate * decay(3.0, .4), 0, .7)
    place(b, impact(.6, 70, 30, 5), 0, .8)
    for _ in range(5):
        place(b, glitch_burst(.06), rng.uniform(.2, 2.5), .4)
    return reverb(b, .22, 1.0, .5)


def glitch(v):
    b = canvas(.55)
    if v == 0:
        place(b, glitch_burst(.18), 0)
        place(b, glitch_burst(.12), .22, .8)
        place(b, air(.08, 1500, 30), .35, .5)
    else:
        place(b, glitch_burst(.08), 0)
        place(b, glitch_burst(.08), .1, .7)
        place(b, glitch_burst(.15), .2, .9)
        place(b, sine(sweep(1200, 200, .2), .2) * decay(.2, 10), .3, .3)
    return b


def coin(v):
    b = canvas(.7)
    a, c = [("B6", "E7"), ("A6", "D7")][v]
    place(b, crystal(N(a), .5, 9), 0)
    place(b, crystal(N(c), .6, 7), .07)
    return reverb(b, .2, .8, .4)


def count_tick():
    d = .05
    return crystal(N("A7"), d, 70, 1.0) * .6 + hp(noise(d), 5000) * decay(d, 200) * .2


def reward():
    b = canvas(1.4)
    arp(b, ["A6", "B6", "D7", "F#7"], 0, .06, .7, 6, .5)
    for i in range(8):
        place(b, crystal(N(PENTA_HIGH[rng.integers(5, 9)]), .3, 10), .25 + i * .05, .15)
    return reverb(b, .3, 1.1, .6)


def stat_up(v):
    b = canvas(.8)
    place(b, sine(sweep(600, 2400, .25), .25) * swell(.25, .5) * decay(.25, 4), 0, .4)
    arp(b, [["D7"], ["A6", "E7"]][v], .2, .06, .5, 7, .7)
    return reverb(b, .25, 1.0, .3)


def heartbeat():
    b = canvas(1.1)
    for at, g in [(0, 1.0), (.28, .7)]:
        thump = lp(sine(sweep(70, 38, .2), .2) * decay(.2, 18), 300)
        place(b, thump, at, g)
    return b


def raid_enter():
    b = canvas(2.6)
    d = 1.6
    place(b, lp(saw(N("D2") * .55, d) + saw(N("D2") * .565, d), 220) * swell(d, 1.2) * .6, 0)
    place(b, riser(d, 180, 1400, 250, 7000), 0, .8)
    place(b, impact(.9, 95, 32, 4), d)
    place(b, crystal(N("D5"), 1.0, 3), d + .02, .35)
    return reverb(b, .35, 1.4, .8)


def power_down():
    """Decline: the System's light fades out, like a machine spinning down."""
    b = canvas(2.8)
    d = 2.2
    drop = sweep(1, .25, d)
    hum = sum(saw(N(nm) * drop, d) for nm in ["D3", "A3", "D4"]) / 3
    place(b, lp(hum, sweep(2000, 150, d)) * (1 - swell(d, .5)) * .7, 0)
    arp(b, ["A6", "F#6", "D6", "A5"], 0, .16, .9, 4, .35)
    place(b, sub_whomp(.3, 90, 35, 8), d - .1, .8)
    place(b, glitch_burst(.06), d - .05, .35)
    return reverb(b, .4, 1.4, .8, bright=3000)


def quote():
    """Morning message: a soft, hopeful swell."""
    b = canvas(3.4)
    place(b, pad([N("D4"), N("A4"), N("E5"), N("F#5")], 3.2, 1500, 1.0, .5, vibrato=.003), 0, .6)
    place(b, air(2.5, 5000, .9) * swell(2.5, .3), 0, .05)
    arp(b, ["A6", "D7", "F#7"], .7, .35, 2.0, 1.8, .3)
    place(b, crystal(N("D6"), 2.4, 1.5), 1.6, .25)
    return reverb(b, .55, 1.8, 1.2, bright=4000)


# ================================================================ timers
def timer_start():
    """Focus start: a deep gong with a rising crystal."""
    b = canvas(1.4)
    place(b, metal(N("D3"), 1.3, 1.6), 0, .5)
    place(b, sub_whomp(.3, 160, 60, 9), 0, .6)
    arp(b, ["D6", "A6"], .08, .08, .7, 6, .5)
    return reverb(b, .35, 1.3, .6)


def break_start():
    b = canvas(1.6)
    place(b, pad([N("D5"), N("F#5"), N("A5")], 1.4, 2400, .2, 2.0), 0, .4)
    arp(b, ["F#6", "A6", "D7"], .1, .12, 1.0, 3.5, .35)
    place(b, air(1.0, 6000, 3), 0, .06)
    return reverb(b, .45, 1.4, .7)


def lap():
    d = .1
    b = canvas(.3)
    place(b, crystal(N("E7"), d, 40, 1.5), 0, .7)
    place(b, hp(noise(.01), 4000) * decay(.01, 300), 0, .3)
    return reverb(b, .15, .6, .2)


def timer_reset():
    d = .35
    x = lp(noise(d), sweep(5000, 400, d)) * (1 - swell(d, .7))
    b = canvas(.6)
    place(b, x, 0, .7)
    place(b, crystal(N("A5"), .3, 12), .2, .3)
    return reverb(b, .2, .8, .2)


def alarm():
    b = canvas(2.6)
    for rep in range(3):
        for i, nm in enumerate(["E6", "A6", "D7"]):
            tone = crystal(N(nm), .5, 6) + .15 * square(N(nm), .5) * decay(.5, 18)
            place(b, tone, rep * .8 + i * .1, .7)
    return reverb(b, .25, 1.0, .4)


# ================================================================ shadow army
def _dark_choir(d, notes, cutoff=1100, attack=.6, k=.5):
    """Low 'ooh' choir: detuned saws through a vowel-ish band, slow swell."""
    body = pad([N(x) for x in notes], d, cutoff, attack, k, detune=1.006, vibrato=.005)
    formant = lp(hp(body, 300), 900)
    return body * .6 + formant * .8


def _breath(d, f0=400, f1=3000):
    """A whispery rising breath: band-limited noise sweeping upward."""
    x = noise(d)
    return lp(hp(x, sweep(f0 * .5, f1 * .5, d)), sweep(f0, f1, d)) * swell(d, 1.5)


def arise_charge():
    """While the player holds ARISE: a dark pull building from the ground (3 s)."""
    d = 3.0
    b = canvas(3.4)
    place(b, lp(saw(N("D2") * .5, d) + saw(N("D2") * .506, d), sweep(90, 700, d)) * swell(d, 1.3) * .7, 0)
    place(b, _breath(d, 200, 2400), 0, .5)
    place(b, _dark_choir(d, ["D3", "A3", "D4"], 700, 1.5, .1) * swell(d, 2), 0, .5)
    hb = lp(sine(sweep(70, 38, .2), .2) * decay(.2, 18), 300)
    t = 0.0
    while t < d:
        place(b, hb, t, .3 + .5 * t / d)
        t += .7 - .4 * t / d
    return reverb(b, .35, 1.4, .4, bright=2500)


def arise():
    """Extraction succeeded: the shadow rises."""
    b = canvas(5.0)
    place(b, impact(1.6, 80, 26, 2.2, 1.0), 0, 1.0)
    braam_d = 3.2
    braam = sum(saw(f, braam_d) for f in [N("D2"), N("D2") * 1.008, N("A2"), N("D3") * .997, N("D3") * 1.006]) / 5
    cutoff = np.concatenate([sweep(140, 1100, .4), sweep(1100, 200, braam_d)])[:n(braam_d)]
    place(b, np.tanh(2.4 * lp(braam, cutoff)) * attack_decay(braam_d, .05, .7), 0, .85)
    place(b, _dark_choir(3.8, ["D3", "A3", "D4", "E4", "A4"], 1200, .35, .45), .15, .8)
    place(b, _breath(1.6, 300, 5000) * (1 - swell(1.6, 3)), .05, .35)
    arp(b, ["D5", "A5", "D6"], .5, .22, 2.0, 1.6, .22)
    place(b, metal(N("D3"), 2.4, 1.2, .985), .02, .25)
    return reverb(b, .5, 2.0, 1.6, bright=3500)


def arise_fail():
    """The shadow resisted: smoke collapses back into the ground."""
    b = canvas(2.6)
    d = 1.8
    place(b, lp(noise(d), sweep(4000, 150, d)) * (1 - swell(d, .6)), 0, .6)
    place(b, lp(saw(sweep(N("A3"), N("D2"), d), d) + saw(sweep(N("A3") * 1.02, N("D2") * 1.02, d), d), 900) * decay(d, 1.4), 0, .45)
    place(b, sub_whomp(.4, 120, 40, 6), d - .2, .8)
    place(b, glitch_burst(.07), .3, .25)
    return reverb(b, .45, 1.6, .8, bright=2200)


def shadow_march():
    """Four heavy steps with an armour rattle: layered more for bigger armies."""
    b = canvas(1.7)
    for i in range(4):
        at = i * .34
        place(b, lp(sine(sweep(90, 40, .25), .25) * decay(.25, 14), 260), at, 1.0)
        place(b, lp(hp(noise(.12), 900), 4000) * decay(.12, 30), at + .01, .25)
        place(b, metal(N("A3") * (1 + i * .02), .3, 9), at + .02, .12)
    return reverb(b, .3, 1.3, .5, bright=2500)


def clash():
    b = canvas(1.4)
    place(b, metal(N("D5"), 1.2, 3.2, .97), 0, .7)
    place(b, metal(N("A5") * 1.01, 1.0, 4.0), .005, .5)
    place(b, impact(.6, 140, 50, 6, 1.2), 0, .8)
    place(b, hp(noise(.08), 3000) * decay(.08, 40), 0, .5)
    return reverb(b, .3, 1.1, .6)


def boss_roar():
    b = canvas(3.2)
    d = 2.6
    wob = 1 + .06 * sine(7, d) + .03 * sine(13.3, d)
    growl = sum(saw(f * wob, d) for f in [44, 44.6, 66, 88.5]) / 4
    growl = np.tanh(3 * lp(growl, sweep(300, 1400, d) * (1 - .5 * swell(d, 3))))
    env = attack_decay(d, .25, .9)
    place(b, growl * env, 0, .9)
    place(b, lp(hp(noise(d), 200), 1800) * env * .5, 0, .6)
    place(b, impact(1.0, 70, 28, 3, .8), .05, .7)
    return reverb(b, .4, 1.8, 1.0, bright=2000)


def shadow_fall():
    """A shadow dies: a cold reverse swell that cuts to nothing."""
    b = canvas(2.4)
    d = 1.6
    rev = (crystal(N("A5"), d, 2.5) + .7 * crystal(N("D5"), d, 2.5))[::-1]
    place(b, rev * .6, 0)
    place(b, _breath(d, 2500, 300) * .4, 0)
    place(b, sub_whomp(.5, 70, 30, 5), d, .6)
    return reverb(b, .55, 1.8, .7, bright=2500)


def promote():
    b = canvas(3.6)
    for i, at in enumerate([0, .18, .36]):
        place(b, metal(N("A3") * (1 + i * .12), .5, 6), at, .35)
    place(b, riser(.8, 150, 1200, 200, 6000), 0, .5)
    place(b, impact(1.0, 100, 34, 3.5, .8), .8, .8)
    place(b, _dark_choir(2.6, ["D4", "A4", "D5", "E5"], 1600, .25, .7), .82, .7)
    arp(b, ["A6", "D7", "E7"], .9, .12, 1.4, 2.5, .3)
    return reverb(b, .45, 1.6, 1.0)


def realm_open():
    """Entering the Shadow Realm: the ground opens and the army hums."""
    b = canvas(4.0)
    d = 3.6
    place(b, lp(saw(N("D2") * .5, d) + saw(N("D2") * .504, d) + saw(N("A2") * .5, d), sweep(80, 500, d)) * attack_decay(d, 1.2, .5) * .7, 0)
    place(b, _dark_choir(d, ["D3", "A3", "D4"], 800, 1.2, .5), .3, .6)
    place(b, lp(noise(d), 1200) * attack_decay(d, 1.0, .8) * .25, 0)
    place(b, sub_whomp(.6, 110, 32, 4), .05, .7)
    return reverb(b, .5, 2.0, 1.2, bright=2200)


def accent(kind):
    """Signature layer for the army's strongest shadow type."""
    if kind == "knight":
        b = canvas(1.2)
        place(b, metal(N("D4"), 1.0, 3.5, .98), 0, .7)
        place(b, impact(.5, 120, 45, 7, .9), 0, .5)
        return reverb(b, .3, 1.1, .5)
    if kind == "mage":
        b = canvas(1.6)
        place(b, sine(sweep(300, 2400, .5), .5) * swell(.5, .7) * decay(.5, 3), 0, .3)
        arp(b, ["D6", "A6", "E7", "A7"], .15, .07, 1.0, 3.5, .35)
        place(b, air(1.0, 5000, 3), 0, .08)
        return reverb(b, .5, 1.6, .8)
    if kind == "assassin":
        b = canvas(.9)
        place(b, lp(noise(.25), sweep(1500, 9000, .25)) * swell(.25, .4) * decay(.25, 10), 0, .5)
        place(b, metal(N("A6"), .6, 7, 1.04), .18, .45)
        return reverb(b, .25, .9, .4)
    if kind == "guardian":
        b = canvas(1.4)
        place(b, impact(1.2, 80, 28, 3, .6), 0, 1.0)
        place(b, metal(N("D3"), 1.1, 2.5), .01, .35)
        return reverb(b, .35, 1.4, .6, bright=2500)
    # scout
    b = canvas(1.3)
    place(b, lp(hp(noise(1.0), 800), 3000) * attack_decay(1.0, .3, 2.5), 0, .3)
    place(b, metal(N("E5"), .7, 9, .995), .2, .4)
    place(b, crystal(N("A6"), .8, 4), .25, .25)
    return reverb(b, .4, 1.3, .6)


def realm_rumble():
    """Opening the Shadow Realm: the ground groans, a sub-bass swell rises and breaks."""
    b = canvas(4.4)
    d = 3.0
    rumble = lp(noise(d), sweep(60, 260, d)) * swell(d, 1.6)
    place(b, rumble * 1.4, 0, .8)
    place(b, sine(sweep(28, 46, d), d) * swell(d, 1.2), 0, .9)
    place(b, lp(saw(N("D2") * .25, d) + saw(N("D2") * .252, d), 160) * swell(d, 2), 0, .7)
    place(b, _breath(d, 120, 900) * .5, .3, .5)
    place(b, impact(1.4, 70, 22, 2.4, .9), d - .05, 1.0)
    place(b, _dark_choir(1.4, ["D2", "A2", "D3"], 600, .05, 1.2), d - .05, .7)
    return reverb(b, .5, 2.2, 1.4, bright=1600)


def realm_gate():
    """The rift tears open: a ripping swell into a hollow boom."""
    b = canvas(2.6)
    rip = lp(hp(noise(.9), sweep(200, 1500, .9)), sweep(800, 7000, .9)) * swell(.9, 2.4)
    place(b, rip, 0, .7)
    place(b, impact(1.2, 95, 26, 3, 1.1), .88, 1.0)
    place(b, metal(N("D2") * 2, 1.4, 1.6, .97), .9, .35)
    place(b, _breath(1.0, 3000, 200) * .5, .95, .4)
    return reverb(b, .55, 2.0, 1.2, bright=2400)


def shadow_whisper():
    """Many voices murmuring in the dark."""
    b = canvas(3.0)
    rng = np.random.default_rng(7)
    for i in range(9):
        d = .5 + rng.random() * .7
        f0 = 600 + rng.random() * 900
        w = lp(hp(noise(d), f0), f0 * 2.4) * attack_decay(d, .15, 2.5) * (1 + .5 * sine(5 + rng.random() * 6, d))
        place(b, w, rng.random() * 2.2, .25 + rng.random() * .2)
    return reverb(b, .6, 1.8, 1.0, bright=3000)


def eyes_ignite():
    """Eyes light up in the dark: a cold, rising glint."""
    b = canvas(1.4)
    place(b, sine(sweep(400, 1800, .25), .25) * decay(.25, 6), 0, .3)
    place(b, crystal(N("A5"), 1.0, 3.5), .08, .45)
    place(b, crystal(N("E6"), .9, 4.5), .12, .3)
    place(b, hp(noise(.1), 6000) * decay(.1, 30), .06, .2)
    return reverb(b, .5, 1.4, .7)


def card_flip():
    """A shadow card turns over."""
    b = canvas(.8)
    place(b, lp(hp(noise(.22), 1200), sweep(2000, 8000, .22)) * swell(.22, .6) * decay(.22, 8), 0, .55)
    place(b, lp(sine(sweep(160, 70, .15), .15) * decay(.15, 20), 400), .2, .6)
    return reverb(b, .2, .8, .3)


def card_reveal():
    """The card's face shows: a dark glassy chord."""
    b = canvas(2.0)
    for i, x in enumerate(["D4", "A4", "D5", "F#5"]):
        place(b, crystal(N(x), 1.6, 2.6), i * .05, .35)
    place(b, sub_whomp(.4, 140, 50, 6), 0, .4)
    return reverb(b, .5, 1.6, .9)


def resonance():
    """A perfect release on ARISE: a bright resonant bell."""
    b = canvas(1.8)
    place(b, bell(N("D6"), 1.6, 2.2), 0, .6)
    place(b, bell(N("A6"), 1.4, 2.6), .02, .4)
    place(b, impact(.4, 200, 80, 9, .4), 0, .4)
    return reverb(b, .5, 1.4, .8)


def bind_tap():
    """One pull on the rising shadow."""
    b = canvas(.45)
    place(b, lp(sine(sweep(110, 45, .3), .3) * decay(.3, 12), 300), 0, 1.0)
    place(b, lp(noise(.06), 2500) * decay(.06, 40), 0, .25)
    return b


def slash():
    """A blade cuts the air and bites."""
    b = canvas(.9)
    place(b, lp(noise(.18), sweep(1200, 9000, .18)) * swell(.18, .5), 0, .55)
    place(b, metal(N("E5"), .5, 6, 1.03), .15, .5)
    place(b, impact(.35, 160, 60, 10, 1.0), .15, .5)
    return reverb(b, .25, .9, .4)


def arrow():
    """A bowstring snaps and an arrow whistles in."""
    b = canvas(1.0)
    place(b, metal(N("A3"), .3, 12, .98), 0, .5)
    place(b, sine(sweep(2600, 900, .35), .35) * swell(.35, .8) * .3, .05, .5)
    place(b, impact(.3, 220, 90, 12, 1.2), .4, .5)
    return reverb(b, .3, .9, .4)


def orb():
    """A void orb gathers and bursts."""
    b = canvas(1.4)
    place(b, sine(sweep(200, 900, .4), .4) * swell(.4, 1.2) * .5, 0, .6)
    place(b, lp(noise(.4), sweep(300, 3000, .4)) * swell(.4, 2) * .4, 0, .6)
    place(b, impact(.8, 120, 40, 4, .8), .4, .8)
    arp(b, ["D6", "A6"], .42, .05, .8, 4, .25)
    return reverb(b, .45, 1.3, .7)


def shield_bash():
    """A tower shield slams forward."""
    b = canvas(1.0)
    place(b, impact(.8, 90, 30, 4, .5), 0, 1.0)
    place(b, metal(N("D3"), .7, 4), 0, .4)
    place(b, lp(hp(noise(.1), 400), 2000) * decay(.1, 25), 0, .3)
    return reverb(b, .3, 1.1, .5, bright=2500)


def boss_hit():
    """The boss rakes the army with its claws."""
    b = canvas(1.3)
    for i in range(3):
        place(b, lp(hp(noise(.2), 600), sweep(5000, 900, .2)) * decay(.2, 9), i * .08, .5)
    place(b, impact(1.0, 75, 25, 3.5, 1.2), .05, 1.0)
    place(b, np.tanh(3 * lp(saw(48, .6) + saw(48.7, .6), 500)) * decay(.6, 5), 0, .4)
    return reverb(b, .35, 1.3, .7, bright=2000)


def crit():
    """A critical strike: a sharp crack with a bright ring."""
    b = canvas(1.0)
    place(b, impact(.6, 220, 60, 8, 1.6), 0, .9)
    place(b, bell(N("A6"), .8, 4), .01, .3)
    place(b, hp(noise(.05), 4000) * decay(.05, 50), 0, .5)
    return reverb(b, .35, 1.0, .5)


def boss_shatter():
    """The boss breaks apart into embers."""
    b = canvas(3.6)
    place(b, impact(2.0, 70, 20, 1.8, 1.4), 0, 1.0)
    rev = (crystal(N("D5"), 1.2, 2) + crystal(N("A5"), 1.2, 2))[::-1]
    place(b, rev * .4, 0)
    for i in range(14):
        place(b, crystal(N(["D6", "A6", "E6", "F#6"][i % 4]) * (1 + i * .003), .5, 6), .1 + i * .07, .12)
    place(b, lp(noise(2.0), sweep(6000, 300, 2.0)) * decay(2.0, 1.5) * .4, 0)
    return reverb(b, .55, 2.2, 1.6, bright=3000)


SOUNDS = {
    # shadow army (v2)
    "sfx_realm_rumble": (realm_rumble, .89), "sfx_realm_gate": (realm_gate, .89), "sfx_shadow_whisper": (shadow_whisper, .6),
    "sfx_eyes_ignite": (eyes_ignite, .75), "sfx_card_flip": (card_flip, .7), "sfx_card_reveal": (card_reveal, .75),
    "sfx_resonance": (resonance, .8), "sfx_bind_tap": (bind_tap, .8), "sfx_slash": (slash, .8), "sfx_arrow": (arrow, .8),
    "sfx_orb": (orb, .8), "sfx_shield_bash": (shield_bash, .85), "sfx_boss_hit": (boss_hit, .89), "sfx_crit": (crit, .85),
    "sfx_boss_shatter": (boss_shatter, .89),
    # shadow army
    "sfx_arise_charge": (arise_charge, .8), "sfx_arise": (arise, .89), "sfx_arise_fail": (arise_fail, .8),
    "sfx_shadow_march": (shadow_march, .85), "sfx_clash": (clash, .85), "sfx_boss_roar": (boss_roar, .89),
    "sfx_shadow_fall": (shadow_fall, .8), "sfx_promote": (promote, .89), "sfx_realm_open": (realm_open, .85),
    "sfx_accent_knight": (lambda: accent("knight"), .8), "sfx_accent_mage": (lambda: accent("mage"), .8),
    "sfx_accent_assassin": (lambda: accent("assassin"), .8), "sfx_accent_guardian": (lambda: accent("guardian"), .85),
    "sfx_accent_scout": (lambda: accent("scout"), .8),
    # UI
    "sfx_click_1": (lambda: click(0), .7), "sfx_click_2": (lambda: click(1), .7), "sfx_click_3": (lambda: click(2), .7),
    "sfx_type_1": (lambda: type_tick(0), .35), "sfx_type_2": (lambda: type_tick(1), .35), "sfx_type_3": (lambda: type_tick(2), .35),
    "sfx_whoosh_1": (lambda: whoosh(0), .6), "sfx_whoosh_2": (lambda: whoosh(1), .6), "sfx_whoosh_3": (lambda: whoosh(2), .6),
    "sfx_toggle_on": (toggle_on, .7), "sfx_toggle_off": (toggle_off, .6),
    "sfx_system_open_1": (lambda: system_open(0), .85), "sfx_system_open_2": (lambda: system_open(1), .85),
    "sfx_system_open_3": (lambda: system_open(2), .85),
    "sfx_panel_close": (panel_close, .6), "sfx_deny": (deny, .6), "sfx_select": (select, .75),
    # game
    "sfx_gate_open": (gate_open, .85), "sfx_seal": (seal, .8), "sfx_shing": (shing, .75), "sfx_quest_accept": (quest_accept, .8),
    "sfx_dungeon_clear_low": (lambda: dungeon_clear(0), .89), "sfx_dungeon_clear": (lambda: dungeon_clear(1), .89),
    "sfx_dungeon_clear_high": (lambda: dungeon_clear(2), .89),
    "sfx_level_up": (level_up, .89), "sfx_rank_up": (rank_up, .89), "sfx_penalty": (penalty, .85),
    "sfx_glitch_1": (lambda: glitch(0), .6), "sfx_glitch_2": (lambda: glitch(1), .6),
    "sfx_coin_1": (lambda: coin(0), .7), "sfx_coin_2": (lambda: coin(1), .7), "sfx_count_tick": (count_tick, .4),
    "sfx_reward": (reward, .8), "sfx_stat_up_1": (lambda: stat_up(0), .75), "sfx_stat_up_2": (lambda: stat_up(1), .75),
    "sfx_heartbeat": (heartbeat, .89), "sfx_raid_enter": (raid_enter, .89),
    "sfx_power_down": (power_down, .85), "sfx_quote": (quote, .75),
    # timers
    "sfx_timer_start": (timer_start, .8), "sfx_break_start": (break_start, .7), "sfx_lap": (lap, .6),
    "sfx_timer_reset": (timer_reset, .6), "sfx_alarm": (alarm, .89),
}

# Sounds replaced by variants in this version.
OBSOLETE = ["sfx_click", "sfx_type", "sfx_whoosh", "sfx_system_open", "sfx_glitch", "sfx_coin", "sfx_stat_up"]

if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    only = set(sys.argv[2:])
    for old in OBSOLETE:
        p = os.path.join(OUT, old + ".wav")
        if os.path.exists(p) and not only:
            os.remove(p)
    for name, (fn, peak) in SOUNDS.items():
        if not only or name in only:
            write(name, fn(), peak)
