"""Source-filter voices and physical textures, to replace the too-synthetic layers in the first reel.
Voice = a jittery glottal pulse train (per-period jitter, shimmer, fry and breaks) plus aspiration noise, through a
cascade of formant resonators that glide frame by frame. Textures (creaks, drips, sac breathing) come from excited
resonators and filtered noise grains, never from steady oscillators."""
import numpy as np
from scipy.signal import lfilter
RATE = 44100


def n_(d):
    return int(d * RATE)


def resonator(f, bw):
    r = np.exp(-np.pi * bw / RATE)
    th = 2 * np.pi * f / RATE
    a = [1, -2 * r * np.cos(th), r * r]
    b = [1 - r]  # roughly unity peak
    return b, a


def glottal(rng, f0, d, jitter=0.04, shimmer=0.25, fry=0.0, breaks=0.0, open_q=0.6):
    """f0: callable t->Hz or (times, values) pairs; returns pulse train source (derivative-ish of a raised cosine)."""
    n = n_(d)
    x = np.zeros(n)
    t = 0.0
    amp_walk = 1.0
    while t < d:
        f = f0(t)
        T = (1.0 / f) * (1 + rng.normal(0, jitter))
        if fry and rng.random() < fry:
            T *= rng.uniform(1.6, 2.4)          # a dropped, creaky period
        if breaks and rng.random() < breaks:
            t += T * rng.uniform(1, 3); continue  # voice catches
        amp_walk = 0.85 * amp_walk + 0.15 * (1 + rng.normal(0, shimmer))
        L = max(4, int(T * RATE * open_q))
        i = int(t * RATE)
        ph = np.linspace(0, np.pi, L)
        pulse = -np.sin(2 * ph) * np.sin(ph) * amp_walk   # open then sharp close
        m = min(L, n - i)
        if m > 0:
            x[i:i + m] += pulse[:m]
        t += T
    return x


def contour(points):
    ts = np.array([p[0] for p in points]); vs = np.array([p[1] for p in points])
    return lambda t: float(np.interp(t, ts, vs))


def formant_filter(src, formants, d, frame=0.01):
    """formants: list of (callable t->(f, bw, gain)). Frame-wise cascade with carried state."""
    out = np.zeros_like(src)
    for fm in formants:
        y = np.zeros_like(src)
        zi = np.zeros(2)
        step = n_(frame)
        for i in range(0, len(src), step):
            t = i / RATE
            f, bw, g = fm(t)
            b, a = resonator(f, bw)
            seg, zi = lfilter(b, a, src[i:i + step], zi=zi)
            y[i:i + step] = seg * g
        out += y
    return out


def vowel(points):
    """points: [(t, f1, f2, f3)] -> three formant callables with bandwidths."""
    ts = np.array([p[0] for p in points])
    cols = [np.array([p[k] for p in points]) for k in (1, 2, 3)]
    bws = (90, 140, 220); gains = (1.0, 0.55, 0.25)
    return [(lambda t, c=c, bw=bw, g=g: (float(np.interp(t, ts, c)), bw, g)) for c, bw, g in zip(cols, bws, gains)]


def voice(rng, d, f0pts, vowelpts, breath=0.5, jitter=0.04, shimmer=0.25, fry=0.0, breaks=0.0, wet=0.0, rough=0.0):
    src = glottal(rng, contour(f0pts), d, jitter, shimmer, fry, breaks)
    asp = rng.standard_normal(n_(d)) * breath * 0.25
    # aspiration rides the glottal cycle a little, so it sounds like breath through a throat, not hiss beside it
    env_g = np.convolve(np.abs(src), np.ones(200) / 200, mode='same')
    asp *= 0.5 + 0.5 * env_g / (env_g.max() + 1e-9)
    x = formant_filter(src + asp, vowel(vowelpts), d)
    if rough:  # fibre in the throat: sparse crackle inside the same formants
        cr = np.zeros(n_(d)); k = int(d * 120 * rough)
        idx = rng.integers(0, n_(d), k); cr[idx] = rng.uniform(-1, 1, k)
        x += formant_filter(cr * 3, vowel(vowelpts), d) * rough
    if wet:
        x += bubbles(rng, d, 18) * wet * np.abs(x).max()
    shape = np.minimum(1, np.arange(n_(d)) / n_(0.03)) * np.clip((n_(d) - np.arange(n_(d))) / n_(min(0.25, d * 0.4)), 0, 1)
    x = x * shape
    return x / (np.abs(x).max() + 1e-9)


def bubbles(rng, d, rate=10):
    """wet pops: each a short decaying resonance whose pitch rises (a real bubble), not a noise burst"""
    x = np.zeros(n_(d)); t = rng.exponential(1 / rate)
    while t < d - 0.05:
        L = n_(rng.uniform(0.01, 0.03)); tt = np.arange(L) / RATE
        f = rng.uniform(300, 1200) * (1 + 3 * tt / tt[-1] * 0.3)
        s = np.sin(2 * np.pi * np.cumsum(f) / RATE) * np.exp(-tt * rng.uniform(80, 200))
        i = n_(t); m = min(L, len(x) - i); x[i:i + m] += s[:m] * rng.uniform(0.2, 1)
        t += rng.exponential(1 / rate)
    return x


def drip(rng):
    """a drop: tiny impulse into a short, slightly falling resonance plus a soft splash"""
    d = 0.18; L = n_(d); tt = np.arange(L) / RATE
    f0 = rng.uniform(700, 1600)
    f = f0 * (1 + 0.5 * np.exp(-tt * 60))
    s = np.sin(2 * np.pi * np.cumsum(f) / RATE) * np.exp(-tt * rng.uniform(40, 70)) * 0.6
    sp = rng.standard_normal(L) * np.exp(-tt * 120) * 0.15
    b, a = resonator(f0 * 2.3, 600)
    return s + lfilter(b, a, sp) * 3


def creak(rng, d, f=(180, 420, 1100), rate=(40, 90), dry=0.0):
    """stick-slip friction: irregular impulses (rate wanders) exciting a few fixed wood/fibre modes"""
    n = n_(d); x = np.zeros(n); t = 0.0
    r0, r1 = rate
    while t < d:
        u = t / d
        r = r0 + (r1 - r0) * (0.5 - 0.5 * np.cos(np.pi * u)) * rng.uniform(0.6, 1.4)
        i = n_(t)
        if i < n:
            x[i] += rng.uniform(0.3, 1.0) * np.sin(np.pi * u) ** 0.5
        t += rng.exponential(1 / r) * 0.5 + 0.5 / r
    y = np.zeros(n)
    for k, fk in enumerate(f):
        b, a = resonator(fk * rng.uniform(0.97, 1.03), fk * 0.06)
        y += lfilter(b, a, x) * (1.0 / (k + 1))
    if dry:
        y += x * dry
    return y / (np.abs(y).max() + 1e-9)


def wet_breath(rng, d, inhale=0.4, depth=1.0):
    """a sac drawing in and letting go: noise through a low, wide resonance, with a few wet pops on the release"""
    n = n_(d); tt = np.arange(n) / RATE
    a_len = int(n * inhale)
    envl = np.concatenate([np.sin(np.linspace(0, np.pi / 2, a_len)) ** 2,
                           np.cos(np.linspace(0, np.pi / 2, n - a_len)) ** 1.5])
    src = rng.standard_normal(n) * envl
    b, a = resonator(rng.uniform(220, 320), 180)
    y = lfilter(b, a, src)
    b2, a2 = resonator(rng.uniform(700, 900), 400)
    y += lfilter(b2, a2, src) * 0.4
    pops = np.zeros(n); pops[a_len:] = bubbles(rng, (n - a_len) / RATE, 9)[:n - a_len] * 0.15
    y = y / (np.abs(y).max() + 1e-9)
    return (y + pops) * depth


def breath(rng, d, f=(500, 1500), rasp=0.0):
    """human breath: noise through two moving throat resonances; rasp = irregular fry pulses, not a steady wobble"""
    n = n_(d); tt = np.arange(n) / RATE
    envl = np.sin(np.pi * tt / d) ** 1.5
    src = rng.standard_normal(n) * envl
    y = np.zeros(n)
    for fc, g in ((f[0], 1.0), (f[1], 0.5)):
        b, a = resonator(fc * rng.uniform(0.9, 1.1), fc * 0.5)
        y += lfilter(b, a, src) * g
    if rasp:
        fry = glottal(rng, lambda t: rng.uniform(28, 45), d, jitter=0.3, shimmer=0.6, fry=0.3)
        b, a = resonator(f[0], 300)
        y += lfilter(b, a, fry) * envl * rasp * 4
    return y / (np.abs(y).max() + 1e-9)


def breathing(rng, d, period=3.6, f=(400, 1400), rasp=0.0):
    x = np.zeros(n_(d)); at = rng.uniform(0, period * 0.5)
    while at < d - 1.0:
        for off, ln, g, ff in ((0, period * 0.36, 0.55, (f[0] * 1.2, f[1] * 1.1)), (period * 0.42, period * 0.48, 1.0, f)):
            s = breath(rng, ln, ff, rasp) * g
            i = n_(at + off); m = min(len(s), len(x) - i)
            if m > 0: x[i:i + m] += s[:m]
        at += period * rng.uniform(0.85, 1.2)
    return x
