"""Synthesises the Backrooms' sounds (rf136): the fluorescent hum that fills Level 0 (a seamless 8 s loop:
120 Hz ballast hum and its harmonics, a faint electrical buzz, a slow swell, room tone) and three distant
noises (a far-off thud, footsteps somewhere else, a door closing a long way away), all heard through a lot
of carpet and drywall. Deterministic. Needs numpy and ffmpeg (libvorbis): python3 tools/gen_backrooms_sounds.py
rf150 adds the deeper levels' hums and far-off noises (the parkade, the boiler rooms, the pool rooms); pass
"levels" to make only those: python3 tools/gen_backrooms_sounds.py levels
rf156 adds the Mall, the Hotel, the School and the Library: python3 tools/gen_backrooms_sounds.py rf156
rf178 makes the Pool Rooms' hum calm and sad instead of a wash of water: python3 tools/gen_backrooms_sounds.py pool"""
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
    """The pool rooms (rf178; the old one was a lapping wash): calm and sad. A soft organ-like pad drifting between two
    chords (D minor nine, then B flat major seven, and back) through a huge tiled hall, a slow swell of still water
    under it, now and then a high note like a drop falling into a pool somewhere, ringing on and on off the tile.
    32 s; every partial completes whole cycles in the loop and the reverb's tail folds back over its start."""
    rng = np.random.default_rng(1771)
    T = 32
    n = T * RATE
    t = np.arange(n) / RATE

    def q(f):  # a frequency that completes whole cycles in the loop
        return round(f * T) / T

    def voice(f, a):
        f = q(f)
        w = np.sin(2 * np.pi * f * t + rng.uniform(0, 6.3)) + 0.18 * np.sin(2 * np.pi * 2 * f * t + rng.uniform(0, 6.3))
        w += 0.7 * np.sin(2 * np.pi * (f + 3 / T) * t + rng.uniform(0, 6.3))  # a slow beat against itself
        return a * w

    dm9 = sum(voice(f, a) for f, a in ((73.42, 0.55), (110.0, 0.5), (174.61, 0.4), (261.63, 0.28), (329.63, 0.2)))
    bbmaj7 = sum(voice(f, a) for f, a in ((58.27, 0.55), (87.31, 0.5), (146.83, 0.4), (220.0, 0.3), (349.23, 0.18)))
    turn = 0.5 + 0.5 * np.cos(2 * np.pi * t / T)
    pad = dm9 * turn + bbmaj7 * (1 - turn)
    pad *= 0.8 + 0.2 * np.sin(2 * np.pi * t / 8) ** 2  # it breathes
    pad /= np.abs(pad).max()
    # Still water: barely moving, deep and slow.
    water = noise_loop(rng, n, 220) * (0.6 + 0.4 * np.sin(2 * np.pi * t / 16) ** 2)
    air = noise_loop(rng, n, 1800)
    # Drops: a soft high note now and then, picked from the chord that's sounding.
    drops = np.zeros(n)
    for at, f in ((2.5, 587.33), (9.0, 880.0), (13.5, 698.46), (19.0, 466.16), (24.5, 587.33), (29.0, 698.46)):
        k = int(2.5 * RATE)
        u = np.arange(k) / RATE
        d = np.sin(2 * np.pi * f * u) * np.exp(-u * 2.2) * np.minimum(1, u / 0.004)
        d += 0.25 * np.sin(2 * np.pi * 2 * f * u) * np.exp(-u * 5)
        j = int(at * RATE)
        end = min(n, j + k)
        drops[j:end] += d[:end - j]
    x = 0.55 * pad + 0.1 * water + 0.03 * air + 0.16 * drops
    x = looped(fft_reverb(x, 5.0, rng, 0.72, 3200, 3.5), n)  # tile: long, and soft at the top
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


# ---- rf156: the Mall, the Hotel, the School, the Library ------------------------------------------------

def tone(t, f, a=1.0):
    return a * np.sin(2 * np.pi * f * t)


def mall_hum():
    """The mall: air handlers on the roof, and a muzak loop playing to no one a long way off (slow chords
    through the ceiling, all the treble gone)."""
    rng = np.random.default_rng(1541)
    n = 8 * RATE
    t = np.arange(n) / RATE
    hvac = noise_loop(rng, n, 220) + 0.3 * sum(tone(t, f, a) for f, a in ((45, 1.0), (90, 0.4)))
    chords = ((220.0, 277.18, 329.63), (196.0, 246.94, 311.13), (174.61, 220.0, 261.63), (196.0, 246.94, 293.66))
    music = np.zeros(n)
    for i, chord in enumerate(chords):
        j = i * 2 * RATE
        k = 2 * RATE
        tt = np.arange(k) / RATE
        env = np.minimum(1, tt / 0.3) * np.minimum(1, (2 - tt) / 0.4)
        music[j:j + k] += env * sum(tone(tt, f) + 0.3 * tone(tt, 2 * f) for f in chord) * (1 + 0.1 * tone(tt, 5))
    music = lowpass(music, 500)
    x = 0.55 * hvac / np.abs(hvac).max() + 0.25 * music / np.abs(music).max()
    x = looped(fft_reverb(x, 2.5, rng, 0.6, 1500, 5.0), n)
    save("mall_hum", x, 0.42)


def hotel_hum():
    """The hotel: thick carpet and still air, the air conditioning's low breath, a lift motor somewhere in the walls."""
    rng = np.random.default_rng(1542)
    n = 8 * RATE
    t = np.arange(n) / RATE
    air = noise_loop(rng, n, 160)
    motor = sum(tone(t, f, a) for f, a in ((50, 0.6), (100, 1.0), (150, 0.25)))
    motor *= 0.5 + 0.5 * np.sin(np.pi * t / 8) ** 2  # the lift running up, and stopping
    x = 0.7 * air + 0.15 * motor / np.abs(motor).max()
    x = looped(fft_reverb(x, 0.8, rng, 0.25, 700), n)  # a dead, carpeted space
    save("hotel_hum", x, 0.35)


def school_hum():
    """The school: tube lights buzzing in an empty corridor, a radiator ticking, a hard, echoing room tone."""
    rng = np.random.default_rng(1543)
    n = 8 * RATE
    t = np.arange(n) / RATE
    buzz = sum(tone(t, f, a) for f, a in ((100, 0.5), (200, 1.0), (300, 0.4), (400, 0.2)))
    air = noise_loop(rng, n, 1200)
    x = 0.25 * buzz / np.abs(buzz).max() + 0.3 * air
    for at in (0.7, 2.9, 3.4, 6.6):  # the radiator
        j = int(at * RATE)
        k = int(0.03 * RATE)
        tick = rng.standard_normal(k) * np.exp(-np.arange(k) / RATE * 200)
        x[j:j + k] += 0.35 * (tick - lowpass(tick, 1500))
    x = looped(fft_reverb(x, 2.0, rng, 0.5, 3000, 5.0), n)  # block walls and lino
    save("school_hum", x, 0.38)


def library_hum():
    """The library: almost nothing. Room tone soaked up by books, and a clock ticking somewhere."""
    rng = np.random.default_rng(1544)
    n = 8 * RATE
    air = noise_loop(rng, n, 400)
    x = 0.4 * air
    for i in range(8):  # one tick a second
        j = int((i + 0.25) * RATE)
        k = int(0.02 * RATE)
        tt = np.arange(k) / RATE
        x[j:j + k] += 0.5 * np.sin(2 * np.pi * (2400 if i % 2 else 2000) * tt) * np.exp(-tt * 300)
    x = looped(fft_reverb(x, 1.6, rng, 0.45, 2200), n)
    save("library_hum", x, 0.3)


def rf156_distant():
    rng = np.random.default_rng(1545)
    # The mall: a shutter rattling down, then (2) a PA chime, with no announcement after it.
    k = int(1.4 * RATE)
    tt = np.arange(k) / RATE
    rattle = rng.standard_normal(k) * (0.6 + 0.4 * (np.sin(2 * np.pi * 22 * tt) > 0.3)) * np.minimum(1, tt / 0.05)
    rattle = lowpass(rattle, 1400) * np.where(tt < 1.2, 1, np.exp(-(tt - 1.2) * 20))
    rattle = np.concatenate([rattle, 0.8 * thud(rng, 0.4, 400)])
    save("mall_distant_1", fft_reverb(rattle, 2.6, rng, 0.75, 1500), 0.5)
    chime = np.zeros(int(1.8 * RATE))
    for i, f in enumerate((659.25, 523.25, 392.0)):
        j = int(i * 0.45 * RATE)
        tt = np.arange(len(chime) - j) / RATE
        chime[j:] += (tone(tt, f) + 0.3 * tone(tt, 2 * f)) * np.exp(-tt * 2.5)
    save("mall_distant_2", fft_reverb(lowpass(chime, 1600), 2.8, rng, 0.8, 1500), 0.4)
    # The hotel: a lift's bell, then (2) a room door pulled shut down the corridor.
    tt = np.arange(int(1.5 * RATE)) / RATE
    ding = (tone(tt, 1318.5) + 0.5 * tone(tt, 2637) + 0.2 * tone(tt, 3520)) * np.exp(-tt * 3)
    save("hotel_distant_1", fft_reverb(lowpass(ding, 2500), 1.2, rng, 0.4, 2000), 0.35)
    n = int(0.05 * RATE)
    latch = rng.standard_normal(n) * np.exp(-np.arange(n) / RATE * 120)
    x = np.concatenate([0.7 * thud(rng, 0.35, 260), latch * 0.4])
    save("hotel_distant_2", fft_reverb(x, 1.0, rng, 0.35, 900), 0.5)
    # The school: a bell ringing for a lesson that never starts, then (2) a locker slammed far off.
    k = int(2.2 * RATE)
    tt = np.arange(k) / RATE
    bell = (tone(tt, 880) + 0.6 * tone(tt, 1760) + 0.3 * tone(tt, 2640)) * (0.5 + 0.5 * np.sign(np.sin(2 * np.pi * 18 * tt)))
    bell *= np.minimum(1, tt / 0.02) * np.where(tt < 1.8, 1, np.exp(-(tt - 1.8) * 12))
    save("school_distant_1", fft_reverb(lowpass(bell, 2200), 2.2, rng, 0.7, 2500), 0.35)
    n = int(0.12 * RATE)
    clang = rng.standard_normal(n) * np.exp(-np.arange(n) / RATE * 40)
    tt = np.arange(n) / RATE
    clang = clang * 0.4 + (tone(tt, 310) + 0.6 * tone(tt, 523)) * np.exp(-tt * 30)
    save("school_distant_2", fft_reverb(np.concatenate([clang, 0.5 * thud(rng, 0.3, 300)]), 2.0, rng, 0.7, 2500), 0.5)
    # The library: a book falling flat, then (2) a trolley's wheel squeaking, a few times, slowly.
    n = int(0.03 * RATE)
    slap = rng.standard_normal(n) * np.exp(-np.arange(n) / RATE * 160)
    save("library_distant_1", fft_reverb(np.concatenate([slap, 0.6 * thud(rng, 0.25, 350)]), 1.8, rng, 0.6, 1800), 0.5)
    squeak = np.zeros(int(2.4 * RATE))
    for i in range(3):
        j = int(i * 0.7 * RATE)
        tt = np.arange(int(0.18 * RATE)) / RATE
        f = 1900 + 300 * np.sin(np.pi * tt / 0.18)
        squeak[j:j + len(tt)] += np.sin(2 * np.pi * np.cumsum(f) / RATE) * np.sin(np.pi * tt / 0.18)
    save("library_distant_2", fft_reverb(lowpass(squeak, 2600), 1.8, rng, 0.65, 1800), 0.3)


def rf156():
    mall_hum()
    hotel_hum()
    school_hum()
    library_hum()
    rf156_distant()


if __name__ == "__main__":
    import sys
    if sys.argv[1:] == ["levels"]:
        levels()
    elif sys.argv[1:] == ["rf156"]:
        rf156()
    elif sys.argv[1:] == ["pool"]:
        pool_hum()
    else:
        hum()
        distant()
        levels()
        rf156()
