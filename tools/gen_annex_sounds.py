"""Synthesises the Annex's ambience (polish package 14; it used to borrow the basalt deltas loop, the soul sand
valley's mood and a beacon's hum) and the pocket's, which had none. Same approach as gen_backrooms_sounds.py:

  annex/hum          a seamless 12 s loop: wind over a dead plain, the Hives breathing somewhere under it (a slow
                     38 Hz inhale and exhale), the Lattice singing faintly as the wind crosses it, chitin creaking.
  annex/distant_1-4  heard now and then, a long way off: a Hive pulse (a boom and a rising groan), a girder
                     shearing, a Hunter's screech, a Works hammering three times.
  annex/mood_1-2     the mood sound, in dark places: something skittering close by, then a slow breath.
  pocket/hum         a seamless 10 s loop, barely there: pressure, a low tone, two high partials drifting.

Loops are filtered and reverberated circularly (by FFT over exactly one loop) so they have no seam.
Deterministic. Needs numpy and ffmpeg (libvorbis): python3 tools/gen_annex_sounds.py"""
import os, subprocess, tempfile, wave
import numpy as np

RATE = 44100
SOUNDS = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/assets/relicforge/sounds")


def shape(f, lo, hi, order=2):
    h = np.ones_like(f)
    if hi:
        h /= np.sqrt(1 + (f / hi) ** (2 * order))
    if lo:
        h /= np.sqrt(1 + (lo / np.maximum(f, 1e-3)) ** (2 * order))
    return h


def cfilt(x, lo=None, hi=None, order=2):
    """Filters one loop circularly: what rings past the end comes back in at the start."""
    f = np.fft.rfftfreq(len(x), 1 / RATE)
    return np.fft.irfft(np.fft.rfft(x) * shape(f, lo, hi, order), len(x))


def filt(x, lo=None, hi=None, order=2):
    n = len(x)
    size = 1 << (n + RATE - 1).bit_length()
    f = np.fft.rfftfreq(size, 1 / RATE)
    return np.fft.irfft(np.fft.rfft(x, size) * shape(f, lo, hi, order), size)[:n]


def tail(seconds, rng, bright):
    n = int(seconds * RATE)
    t = np.arange(n) / RATE
    ir = filt(rng.standard_normal(n) * np.exp(-t * 6.9 / seconds), 60, bright)
    return ir / np.sqrt((ir ** 2).sum())


def creverb(x, seconds, wet, rng, bright=2500):
    """Circular reverb for a loop."""
    ir = np.zeros(len(x))
    t = tail(seconds, rng, bright)
    ir[:len(t)] = t
    return x * (1 - wet) + np.fft.irfft(np.fft.rfft(x) * np.fft.rfft(ir), len(x)) * wet


def reverb(x, seconds, wet, rng, bright=2500):
    t = tail(seconds, rng, bright)
    m = len(x) + len(t) - 1
    size = 1 << (m - 1).bit_length()
    wetted = np.fft.irfft(np.fft.rfft(x, size) * np.fft.rfft(t, size), size)[:m]
    return np.concatenate([x, np.zeros(len(t) - 1)]) * (1 - wet) + wetted * wet


def whole(f, seconds):
    """The nearest frequency that completes whole cycles in a loop."""
    return round(f * seconds) / seconds


def save(name, x, peak):
    x = x - x.mean()
    x = x / (np.abs(x).max() + 1e-9) * peak
    path = os.path.join(SOUNDS, name + ".ogg")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        wav = os.path.join(tmp, "x.wav")
        with wave.open(wav, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(RATE)
            w.writeframes((x * 32767).astype("<i2").tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-c:a", "libvorbis", "-q:a", "4", path], check=True)
    print(name, "%.1fs" % (len(x) / RATE))


def thud(rng, length, cutoff, f=50):
    n = int(length * RATE)
    t = np.arange(n) / RATE
    x = rng.standard_normal(n) * np.exp(-t * 35) * 0.5 + np.sin(2 * np.pi * f * t * (1 + 0.5 * np.exp(-t * 18))) * np.exp(-t * 7)
    return filt(x, None, cutoff)


def at(buf, sig, seconds, loop=False):
    j = int(seconds * RATE)
    if loop:  # wraps round the end of a loop
        idx = (j + np.arange(len(sig))) % len(buf)
        np.add.at(buf, idx, sig)
    else:
        end = min(len(buf), j + len(sig))
        buf[j:end] += sig[:end - j]


# ---- the Annex ----------------------------------------------------------------------------------------

def annex_hum():
    rng = np.random.default_rng(1401)
    T = 12
    n = T * RATE
    t = np.arange(n) / RATE
    gust = 0.55 + 0.25 * np.sin(2 * np.pi * t / 12 + 0.7) + 0.15 * np.sin(2 * np.pi * t / 4 + 2.1) + 0.05 * np.sin(2 * np.pi * t / 3)
    wind = cfilt(rng.standard_normal(n), 180, 900) * gust
    wind += 0.5 * cfilt(rng.standard_normal(n), 40, 160)  # the plain's low rumble
    wind /= np.abs(wind).max()
    breath = (0.5 - 0.5 * np.cos(2 * np.pi * t / 4)) ** 1.5  # three slow breaths to the loop
    hive = sum(a * np.sin(2 * np.pi * whole(f, T) * t + rng.uniform(0, 6.3)) for f, a in ((38, 1.0), (57, 0.45), (76, 0.2)))
    hive = hive * (0.25 + 0.75 * breath)
    hive += 0.4 * cfilt(rng.standard_normal(n), 30, 120) * breath
    hive /= np.abs(hive).max()
    sing = sum(a * np.sin(2 * np.pi * whole(f, T) * t + rng.uniform(0, 6.3)) for f, a in ((1180, 1.0), (1741.5, 0.6), (2499.75, 0.35)))
    sing *= (0.5 - 0.5 * np.cos(2 * np.pi * t / 12)) ** 2 * gust  # it sings when the wind leans on it
    x = 0.55 * wind + 0.5 * hive + 0.035 * sing
    for s in (2.2, 2.31, 7.6, 7.66, 7.8, 10.9):  # chitin creaking, a few dry clicks
        k = int(0.025 * RATE)
        c = rng.standard_normal(k) * np.exp(-np.arange(k) / RATE * 220)
        at(x, 0.12 * filt(c, 900, 5000), s, loop=True)
    x = creverb(x, 2.5, 0.45, rng, 1800)
    save("annex/hum", x, 0.5)


def annex_distant():
    rng = np.random.default_rng(1402)
    # 1: a Hive pulsing, far off: a deep boom, then a groan that rises and dies.
    k = int(2.6 * RATE)
    u = np.arange(k) / RATE
    f = 45 + 30 * (u / 2.6) ** 1.5
    groan = np.sin(2 * np.pi * np.cumsum(f) / RATE) + 0.4 * np.sin(4 * np.pi * np.cumsum(f) / RATE)
    groan = filt(groan * np.sin(np.pi * u / 2.6) ** 1.5, None, 300)
    x = np.zeros(k + RATE)
    at(x, thud(rng, 1.5, 110, 34), 0)
    at(x, 0.6 * groan, 0.4)
    save("annex/distant_1", reverb(x, 3.5, 0.7, rng, 900), 0.6)
    # 2: a girder shearing: metal partials gliding down under a grinding rasp.
    k = int(2.2 * RATE)
    u = np.arange(k) / RATE
    glide = 1 - 0.12 * u / 2.2
    metal = sum(a * np.sin(2 * np.pi * np.cumsum(f0 * glide) / RATE) for f0, a in ((310, 1.0), (467, 0.7), (733, 0.45), (1102, 0.25)))
    rasp = filt(rng.standard_normal(k), 300, 1800) * (0.6 + 0.4 * (np.sin(2 * np.pi * 13 * u) > 0))
    x = (metal * 0.5 + rasp * 0.5) * np.minimum(1, u / 0.15) * np.exp(-u * 1.1)
    x = np.concatenate([x, 0.7 * thud(rng, 0.8, 300, 60)])
    save("annex/distant_2", reverb(filt(x, 60, 2200), 3.0, 0.75, rng, 1500), 0.5)
    # 3: a Hunter's screech, a long way off: a harsh, falling cry with a buzz in it.
    k = int(1.3 * RATE)
    u = np.arange(k) / RATE
    f = 1450 - 600 * (u / 1.3) ** 0.7 + 40 * np.sin(2 * np.pi * 9 * u)
    ph = 2 * np.pi * np.cumsum(f) / RATE
    cry = np.sin(ph) + 0.6 * np.sign(np.sin(ph)) * 0.3 + 0.35 * np.sin(2.01 * ph)
    cry = filt(cry, 500, 2600) * np.minimum(1, u / 0.05) * np.exp(-u * 1.8)
    save("annex/distant_3", reverb(cry, 3.2, 0.8, rng, 1800), 0.38)
    # 4: a Works somewhere, hammering three times, the last one heavier.
    x = np.zeros(int(2.4 * RATE))
    for i, (s, f0) in enumerate(((0.0, 180), (0.62, 172), (1.3, 150))):
        n = int(0.6 * RATE)
        v = np.arange(n) / RATE
        clang = sum(a * np.sin(2 * np.pi * f0 * r * v) * np.exp(-v * d) for r, a, d in ((1, 1, 6), (2.7, 0.6, 9), (4.1, 0.35, 14)))
        clang += 0.6 * rng.standard_normal(n) * np.exp(-v * 60)
        at(x, clang * (1.3 if i == 2 else 1.0), s)
    save("annex/distant_4", reverb(filt(x, 70, 1400), 2.8, 0.75, rng, 1300), 0.5)


def annex_mood():
    rng = np.random.default_rng(1403)
    for v in (1, 2):
        x = np.zeros(int(3.6 * RATE))
        s = 0.1
        for i in range(rng.integers(9, 15)):  # legs on stone, close
            k = int(0.012 * RATE)
            c = rng.standard_normal(k) * np.exp(-np.arange(k) / RATE * 400)
            at(x, filt(c, 1500, 7000) * rng.uniform(0.4, 1.0), s)
            s += rng.uniform(0.03, 0.12) if i % 4 else rng.uniform(0.2, 0.35)
        k = int(1.6 * RATE)  # then a slow breath out
        u = np.arange(k) / RATE
        breath = filt(rng.standard_normal(k), 200, 900) * np.sin(np.pi * u / 1.6) ** 2
        at(x, breath * 0.5, s + 0.3)
        save("annex/mood_%d" % v, reverb(x, 1.2, 0.3, rng, 3000), 0.45)


# ---- the pocket ---------------------------------------------------------------------------------------

def pocket_hum():
    rng = np.random.default_rng(1404)
    T = 10
    n = T * RATE
    t = np.arange(n) / RATE
    air = cfilt(rng.standard_normal(n), 30, 260)
    air /= np.abs(air).max()
    low = np.sin(2 * np.pi * whole(55, T) * t) * (0.8 + 0.2 * np.sin(2 * np.pi * t / 5))
    high = np.sin(2 * np.pi * whole(880, T) * t) + np.sin(2 * np.pi * (whole(880, T) + 0.4) * t)  # beating, slowly
    high += 0.6 * np.sin(2 * np.pi * whole(1320, T) * t + 1.0)
    high *= 0.5 - 0.5 * np.cos(2 * np.pi * t / 10)
    x = 0.6 * air + 0.3 * low + 0.02 * high
    x = creverb(x, 3.0, 0.5, rng, 3000)
    save("pocket/hum", x, 0.4)


if __name__ == "__main__":
    annex_hum()
    annex_distant()
    annex_mood()
    pocket_hum()
