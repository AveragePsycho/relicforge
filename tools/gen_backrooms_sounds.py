"""Synthesises the Backrooms' sounds (rf136): the fluorescent hum that fills Level 0 (a seamless 8 s loop:
120 Hz ballast hum and its harmonics, a faint electrical buzz, a slow swell, room tone) and three distant
noises (a far-off thud, footsteps somewhere else, a door closing a long way away), all heard through a lot
of carpet and drywall. Deterministic. Needs numpy and ffmpeg (libvorbis): python3 tools/gen_backrooms_sounds.py
rf150 adds the deeper levels' hums and far-off noises (the parkade, the boiler rooms, the pool rooms); pass
"levels" to make only those: python3 tools/gen_backrooms_sounds.py levels"""
import os, subprocess, tempfile, wave
import numpy as np

RATE = 44100
OUT = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/assets/relicforge/sounds/backrooms")


def lowpass(x, cutoff):
    """One-pole low-pass, run twice (12 dB/octave)."""
    a = np.exp(-2 * np.pi * cutoff / RATE)
    for _ in range(2):
        y = np.empty_like(x)
        acc = 0.0
        for i in range(len(x)):
            acc = (1 - a) * x[i] + a * acc
            y[i] = acc
        x = y
    return x


def reverb(x, seconds, rng, wet=0.5):
    """Convolves with a decaying noise tail: a big, soft, carpeted space."""
    n = int(seconds * RATE)
    t = np.arange(n) / RATE
    ir = rng.standard_normal(n) * np.exp(-t * 6.0 / seconds)
    ir = lowpass(ir, 1800)
    ir /= np.abs(ir).sum() ** 0.5 * 8
    tail = np.concatenate([np.convolve(x, ir), [0.0]])[: len(x) + n]
    dry = np.concatenate([x, np.zeros(n)])
    return dry * (1 - wet) + tail * wet


def save(name, x, peak):
    x = x / (np.abs(x).max() + 1e-9) * peak
    os.makedirs(OUT, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        wav = os.path.join(tmp, name + ".wav")
        with wave.open(wav, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(RATE)
            w.writeframes((x * 32767).astype("<i2").tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-c:a", "libvorbis", "-q:a", "4",
                        os.path.join(OUT, name + ".ogg")], check=True)


def hum():
    """8 s: every partial completes whole cycles, the noise is cross-faded into itself, so it loops cleanly."""
    rng = np.random.default_rng(129)
    n = 8 * RATE
    t = np.arange(n) / RATE
    x = np.zeros(n)
    for f, a in ((60, 0.10), (120, 1.0), (240, 0.45), (360, 0.22), (480, 0.12), (600, 0.06), (720, 0.05), (1080, 0.02)):
        x += a * np.sin(2 * np.pi * f * t + rng.uniform(0, 2 * np.pi))
    # The buzz: a hard-clipped 120 Hz, high-passed, so it rasps without getting louder.
    buzz = np.clip(np.sin(2 * np.pi * 120 * t) * 6, -1, 1)
    buzz = buzz - lowpass(buzz, 2500)
    x += 0.05 * buzz
    # A slow swell (periods dividing 8 s) so it never sits perfectly still.
    x *= 1 + 0.08 * np.sin(2 * np.pi * t / 4) + 0.04 * np.sin(2 * np.pi * t / 8 * 3)
    # Room tone: soft brown-ish noise, looped with a cross-fade.
    m = n + RATE
    noise = lowpass(rng.standard_normal(m), 400) * 6
    fade = np.linspace(0, 1, RATE)
    loop = noise[:n].copy()
    loop[:RATE] = noise[:RATE] * fade + noise[n:n + RATE] * (1 - fade)
    x += 0.25 * loop / (np.abs(loop).max() + 1e-9)
    save("hum", x, 0.5)


def thud(rng, length, cutoff):
    n = int(length * RATE)
    t = np.arange(n) / RATE
    hit = rng.standard_normal(n) * np.exp(-t * 40) + np.sin(2 * np.pi * 55 * t) * np.exp(-t * 18) * 2
    return lowpass(hit, cutoff)


def distant():
    rng = np.random.default_rng(1290)
    # 1: something heavy, a long way off.
    x = np.concatenate([np.zeros(int(0.05 * RATE)), thud(rng, 0.6, 180)])
    save("distant_1", reverb(x, 2.2, rng, 0.7), 0.6)
    # 2: footsteps somewhere else, unhurried, then they stop.
    steps = np.zeros(int(3.2 * RATE))
    for i, at in enumerate((0.1, 0.62, 1.15, 1.66, 2.2)):
        s = thud(rng, 0.25, 260) * (0.8 + 0.2 * rng.random())
        j = int(at * RATE)
        steps[j:j + len(s)] += s
    save("distant_2", reverb(steps, 1.6, rng, 0.6), 0.45)
    # 3: a door, far away: the latch's click, then the slam.
    n = int(0.08 * RATE)
    click = rng.standard_normal(n) * np.exp(-np.arange(n) / RATE * 120)
    click = click - lowpass(click, 1500)
    x = np.concatenate([click * 0.3, np.zeros(int(0.35 * RATE)), thud(rng, 0.5, 320)])
    save("distant_3", reverb(x, 2.4, rng, 0.7), 0.55)


# ---- rf150: the deeper levels -------------------------------------------------------------------------

def fft_reverb(x, seconds, rng, wet=0.5, cutoff=1800, decay=6.0):
    """reverb() for long sounds: the same decaying-noise tail, convolved by FFT."""
    n = int(seconds * RATE)
    t = np.arange(n) / RATE
    ir = rng.standard_normal(n) * np.exp(-t * decay / seconds)
    ir = lowpass(ir, cutoff)
    ir /= np.abs(ir).sum() ** 0.5 * 8
    m = len(x) + n
    size = 1 << (m - 1).bit_length()
    tail = np.fft.irfft(np.fft.rfft(x, size) * np.fft.rfft(ir, size), size)[:m]
    dry = np.concatenate([x, np.zeros(n)])
    return dry * (1 - wet) + tail * wet


def looped(x, n):
    """Folds a sound's tail (anything past n samples) back over its start, so it loops without a seam."""
    out = x[:n].copy()
    rest = x[n:]
    out[:len(rest)] += rest
    return out


def noise_loop(rng, n, cutoff):
    """Low-passed noise that loops: one second longer, cross-faded into its own start."""
    m = n + RATE
    noise = lowpass(rng.standard_normal(m), cutoff)
    fade = np.linspace(0, 1, RATE)
    loop = noise[:n].copy()
    loop[:RATE] = noise[:RATE] * fade + noise[n:n + RATE] * (1 - fade)
    return loop / (np.abs(loop).max() + 1e-9)


def parkade_hum():
    """The parkade: big extract fans droning somewhere, a sodium lamp's 100 Hz buzz, concrete room tone."""
    rng = np.random.default_rng(1461)
    n = 8 * RATE
    t = np.arange(n) / RATE
    fan = sum(a * np.sin(2 * np.pi * f * t + rng.uniform(0, 6.3)) for f, a in ((25, 0.5), (50, 1.0), (75, 0.3), (100, 0.25), (150, 0.08)))
    fan *= 1 + 0.12 * np.sin(2 * np.pi * t / 2)  # the blades beating
    air = noise_loop(rng, n, 300)
    x = 0.4 * fan / np.abs(fan).max() + 0.5 * air
    x = looped(fft_reverb(x, 1.5, rng, 0.4, 900), n)
    save("parkade_hum", x, 0.45)


def boiler_hum():
    """The boiler rooms: a deep roar of burners, a slow heavy throb, pipes ticking now and then."""
    rng = np.random.default_rng(1462)
    n = 8 * RATE
    t = np.arange(n) / RATE
    roar = noise_loop(rng, n, 140)
    throb = sum(a * np.sin(2 * np.pi * f * t + rng.uniform(0, 6.3)) for f, a in ((32, 1.0), (40, 0.6), (64, 0.3)))
    throb *= 0.6 + 0.4 * np.sin(2 * np.pi * t / 1.6) ** 2  # five beats to the loop
    x = 0.7 * roar + 0.35 * throb / np.abs(throb).max()
    for at in (1.3, 4.9, 6.2):  # pipes ticking as they heat
        j = int(at * RATE)
        k = int(0.04 * RATE)
        tick = rng.standard_normal(k) * np.exp(-np.arange(k) / RATE * 160)
        x[j:j + k] += 0.25 * (tick - lowpass(tick, 2000))
    x = looped(fft_reverb(x, 1.2, rng, 0.35, 1200), n)
    save("boiler_hum", x, 0.5)


def pool_hum():
    """The pool rooms: still air in a huge tiled hall, water lapping at a pool's edge, a filter pump's faint hum."""
    rng = np.random.default_rng(1463)
    n = 8 * RATE
    t = np.arange(n) / RATE
    lap = noise_loop(rng, n, 900) * (0.5 + 0.5 * np.sin(2 * np.pi * t / 2) * np.sin(2 * np.pi * t / 8 * 3))
    pump = sum(a * np.sin(2 * np.pi * f * t + rng.uniform(0, 6.3)) for f, a in ((60, 0.4), (120, 1.0), (240, 0.2)))
    air = noise_loop(rng, n, 2500)
    x = 0.45 * lap + 0.12 * pump / np.abs(pump).max() + 0.12 * air
    x = looped(fft_reverb(x, 3.0, rng, 0.7, 4000, 4.0), n)  # tile: long and bright
    save("pool_hum", x, 0.4)


def level_distant():
    rng = np.random.default_rng(1464)
    # The parkade: a car door shut far off, then (2) a car alarm's chirp that dies.
    n = int(0.06 * RATE)
    clack = rng.standard_normal(n) * np.exp(-np.arange(n) / RATE * 90)
    x = np.concatenate([clack * 0.5, thud(rng, 0.4, 500)])
    save("parkade_distant_1", fft_reverb(x, 2.6, rng, 0.75, 1500), 0.55)
    t = np.arange(int(0.5 * RATE)) / RATE
    chirp = np.sin(2 * np.pi * (1400 + 600 * (t * 8 % 1)) * t) * (t < 0.24) + np.sin(2 * np.pi * 1600 * t) * ((t > 0.3) & (t < 0.38))
    save("parkade_distant_2", fft_reverb(lowpass(chirp, 2200), 2.6, rng, 0.8, 1500), 0.35)
    # The boiler rooms: a pipe groaning as it shifts, then (2) a valve venting.
    t = np.arange(int(1.6 * RATE)) / RATE
    f = 70 + 25 * np.sin(np.pi * t / 1.6) + 6 * np.sin(2 * np.pi * 3 * t)
    phase = 2 * np.pi * np.cumsum(f) / RATE
    groan = (np.sin(phase) + 0.5 * np.sin(2 * phase) + 0.3 * np.sin(3.01 * phase)) * np.sin(np.pi * t / 1.6) ** 0.5
    save("boiler_distant_1", fft_reverb(lowpass(groan, 600), 2.0, rng, 0.6, 900), 0.6)
    k = int(1.2 * RATE)
    hiss = rng.standard_normal(k)
    hiss = (hiss - lowpass(hiss, 1500)) * np.minimum(1, np.arange(k) / (0.05 * RATE)) * np.exp(-np.arange(k) / RATE * 2.5)
    save("boiler_distant_2", fft_reverb(hiss, 1.4, rng, 0.5, 3000), 0.4)
    # The pool rooms: a drip into still water, then (2) a splash, a long way off.
    t = np.arange(int(0.25 * RATE)) / RATE
    drip = np.sin(2 * np.pi * (900 + 1400 * np.exp(-t * 30)) * t) * np.exp(-t * 28)
    save("pool_distant_1", fft_reverb(drip, 3.0, rng, 0.7, 5000, 4.0), 0.45)
    k = int(0.7 * RATE)
    splash = lowpass(rng.standard_normal(k), 1800) * np.exp(-np.arange(k) / RATE * 7) + 0.6 * thud(rng, 0.7, 200)
    save("pool_distant_2", fft_reverb(splash, 3.0, rng, 0.75, 3000, 4.0), 0.5)


def levels():
    parkade_hum()
    boiler_hum()
    pool_hum()
    level_distant()


if __name__ == "__main__":
    import sys
    if sys.argv[1:] == ["levels"]:
        levels()
    else:
        hum()
        distant()
        levels()
