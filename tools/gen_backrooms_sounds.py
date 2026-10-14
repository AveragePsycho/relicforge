"""Synthesises the Backrooms' sounds (rf136): the fluorescent hum that fills Level 0 (a seamless 8 s loop:
120 Hz ballast hum and its harmonics, a faint electrical buzz, a slow swell, room tone) and three distant
noises (a far-off thud, footsteps somewhere else, a door closing a long way away), all heard through a lot
of carpet and drywall. Deterministic. Needs numpy and ffmpeg (libvorbis): python3 tools/gen_backrooms_sounds.py
rf150 adds the deeper levels' hums and far-off noises (the parkade, the boiler rooms, the pool rooms); pass
"levels" to make only those: python3 tools/gen_backrooms_sounds.py levels
rf156 adds the Mall, the Hotel, the School and the Library: python3 tools/gen_backrooms_sounds.py rf156
rf178 makes the Pool Rooms' hum calm and sad instead of a wash of water: python3 tools/gen_backrooms_sounds.py pool
Polish 16 reworks the School's and the Library's hums and gives the School, the Library and the Parkade two more
far-off noises each: python3 tools/gen_backrooms_sounds.py polish16
Abyss step 1 adds the Abyss's hum and far-off noises: python3 tools/gen_backrooms_sounds.py abyss"""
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
    """The school (polish 16): tube lights buzzing in an empty corridor, one of them starting to fail (it stutters
    twice a loop), the heating's low rumble through the floor, a radiator ticking, a hard, echoing room tone."""
    rng = np.random.default_rng(1643)
    n = 8 * RATE
    t = np.arange(n) / RATE
    buzz = sum(tone(t, f, a) for f, a in ((100, 0.5), (200, 1.0), (300, 0.4), (400, 0.2), (600, 0.08)))
    rasp = np.clip(np.sin(2 * np.pi * 100 * t) * 5, -1, 1)
    rasp = rasp - lowpass(rasp, 3000)
    # The failing tube: drops out and catches again, twice, with a crackle as it strikes.
    gate = np.ones(n)
    for at, length in ((2.1, 0.22), (2.45, 0.08), (6.3, 0.35)):
        j, k = int(at * RATE), int(length * RATE)
        gate[j:j + k] = 0.15
        c = int(0.04 * RATE)
        gate[j + k:j + k + c] += rng.standard_normal(c) * 0.6 * np.exp(-np.arange(c) / RATE * 80)
    buzz = buzz / np.abs(buzz).max() * (0.6 + 0.4 * gate) + 0.06 * rasp * gate
    boiler = sum(tone(t, f, a) for f, a in ((37.5, 1.0), (75, 0.5))) * (1 + 0.2 * np.sin(2 * np.pi * t / 8))
    air = noise_loop(rng, n, 1200)
    x = 0.25 * buzz + 0.12 * boiler / np.abs(boiler).max() + 0.28 * air
    for at in (0.7, 2.9, 3.4, 5.15, 6.6):  # the radiator
        j = int(at * RATE)
        k = int(0.03 * RATE)
        tick = rng.standard_normal(k) * np.exp(-np.arange(k) / RATE * 200)
        x[j:j + k] += 0.35 * (tick - lowpass(tick, 1500))
    x = looped(fft_reverb(x, 2.0, rng, 0.5, 3000, 5.0), n)  # block walls and lino
    save("school_hum", x, 0.38)


def library_hum():
    """The library (polish 16): almost nothing. Room tone soaked up by books, a long-case clock's slow tick-tock
    somewhere in the stacks, the old pipes ticking as they cool, and once a loop a page turning a few aisles over."""
    rng = np.random.default_rng(1644)
    n = 16 * RATE
    air = noise_loop(rng, n, 350)
    x = 0.4 * air
    for i in range(16):  # a pendulum: one swing a second, tick and tock a little apart in pitch
        j = int((i + 0.25) * RATE)
        k = int(0.05 * RATE)
        tt = np.arange(k) / RATE
        f = 1100 if i % 2 else 900
        knock = (np.sin(2 * np.pi * f * tt) + 0.5 * np.sin(2 * np.pi * 2.7 * f * tt)) * np.exp(-tt * 120)
        x[j:j + k] += 0.35 * knock
    for at in (3.3, 9.8, 13.1):  # the pipes
        j, k = int(at * RATE), int(0.02 * RATE)
        tick = rng.standard_normal(k) * np.exp(-np.arange(k) / RATE * 250)
        x[j:j + k] += 0.15 * (tick - lowpass(tick, 2000))
    # The page: a soft swish of paper, rising then falling, with a crisp edge at the turn.
    j, k = int(6.4 * RATE), int(0.55 * RATE)
    tt = np.arange(k) / RATE
    swish = rng.standard_normal(k) * np.sin(np.pi * tt / 0.55) ** 2
    swish = swish - lowpass(swish, 1800)
    x[j:j + k] += 0.12 * lowpass(swish, 6000)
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


# ---- polish 16: more far-off noises for the School, the Library and the Parkade -------------------------------

def polish16_distant():
    rng = np.random.default_rng(1646)
    # The school: (3) a basketball bouncing on the gym floor, slowing, and rolling away; (4) the PA clicking on,
    # a breath of hiss and feedback, and clicking off again with nothing said.
    ball = np.zeros(int(3.0 * RATE))
    at, gap, amp = 0.0, 0.55, 1.0
    while gap > 0.06:
        j = int(at * RATE)
        k = int(0.12 * RATE)
        tt = np.arange(k) / RATE
        hit = (np.sin(2 * np.pi * 140 * tt) + 0.6 * np.sin(2 * np.pi * 310 * tt)) * np.exp(-tt * 45)
        hit += 0.3 * rng.standard_normal(k) * np.exp(-tt * 200)
        ball[j:j + k] += amp * hit
        at, gap, amp = at + gap, gap * 0.8, amp * 0.82
    save("school_distant_3", fft_reverb(lowpass(ball, 2400), 2.6, rng, 0.75, 2500, 4.0), 0.45)
    k = int(2.4 * RATE)
    tt = np.arange(k) / RATE
    pa = 0.25 * (rng.standard_normal(k) - lowpass(rng.standard_normal(k), 900)) * (tt > 0.1) * (tt < 2.1)
    pa += 0.35 * np.sin(2 * np.pi * np.cumsum(1250 + 40 * np.sin(2 * np.pi * 0.7 * tt)) / RATE) \
        * np.clip((tt - 0.6) / 0.9, 0, 1) * (tt < 2.1)  # the feedback creeping up
    pa += sum(tone(tt, f, 0.3) for f in (50, 100, 150)) * (tt > 0.1) * (tt < 2.1)
    for c in (0.1, 2.1):
        j, m = int(c * RATE), int(0.02 * RATE)
        pa[j:j + m] += rng.standard_normal(m) * np.exp(-np.arange(m) / RATE * 300)
    save("school_distant_4", fft_reverb(lowpass(pa, 3500), 2.4, rng, 0.7, 2500), 0.32)
    # The library: (3) a "shh" from somewhere in the stacks; (4) footsteps on the parquet, slow, a board creaking.
    k = int(0.9 * RATE)
    tt = np.arange(k) / RATE
    shh = rng.standard_normal(k)
    shh = lowpass(shh - lowpass(shh, 2200), 7000) * np.minimum(1, tt / 0.15) * np.exp(-np.maximum(0, tt - 0.45) * 8)
    save("library_distant_3", fft_reverb(shh, 1.4, rng, 0.55, 2500), 0.3)
    steps = np.zeros(int(4.0 * RATE))
    for i, a in enumerate((0.2, 1.05, 1.9, 2.75)):
        s = thud(rng, 0.25, 420) * (0.8 + 0.2 * rng.random())
        j = int(a * RATE)
        steps[j:j + len(s)] += s
        if i == 2:  # the board giving under the third step
            m = int(0.35 * RATE)
            tm = np.arange(m) / RATE
            f = 330 - 60 * tm / 0.35
            creak = np.sign(np.sin(2 * np.pi * np.cumsum(f) / RATE)) * np.sin(np.pi * tm / 0.35)
            steps[j + int(0.05 * RATE):j + int(0.05 * RATE) + m] += 0.2 * lowpass(creak, 1400)
    save("library_distant_4", fft_reverb(steps, 1.6, rng, 0.55, 1800), 0.45)
    # The parkade: (3) tyres squealing round a ramp a few decks up; (4) a barrier arm lifting, its motor whining,
    # and dropping again for a car that never comes.
    k = int(1.6 * RATE)
    tt = np.arange(k) / RATE
    f = 900 + 250 * np.sin(np.pi * tt / 1.6) + 30 * np.sin(2 * np.pi * 13 * tt)
    squeal = np.sin(2 * np.pi * np.cumsum(f) / RATE) * np.sin(np.pi * tt / 1.6) ** 0.6
    squeal += 0.4 * lowpass(rng.standard_normal(k), 2500) * np.sin(np.pi * tt / 1.6)
    save("parkade_distant_3", fft_reverb(lowpass(squeal, 1800), 2.8, rng, 0.8, 1500, 4.0), 0.3)
    k = int(3.2 * RATE)
    tt = np.arange(k) / RATE
    run = ((tt > 0.1) & (tt < 1.0)) | ((tt > 2.0) & (tt < 2.8))
    motor = (tone(tt, 180) + 0.5 * tone(tt, 360) + 0.2 * tone(tt, 540)) * run
    barrier = np.concatenate([lowpass(motor, 1200), np.zeros(int(0.1 * RATE))])
    clunk = thud(rng, 0.35, 380)
    for at in (1.0, 2.8):
        j = int(at * RATE)
        barrier[j:j + len(clunk)] += 0.8 * clunk
    save("parkade_distant_4", fft_reverb(barrier, 2.6, rng, 0.75, 1500), 0.4)


def polish16():
    school_hum()
    library_hum()
    polish16_distant()


def rf156():
    mall_hum()
    hotel_hum()
    school_hum()
    library_hum()
    rf156_distant()


def abyss_hum():
    """The Abyss (Abyss step 1): deep water all round. A low pressure-rumble that swells and settles, the slow heavy
    thump of a pump a very long way off (once every four seconds), and the faint high singing of chains under strain.
    32 s, looping cleanly like the others."""
    rng = np.random.default_rng(3170)
    T = 32
    n = T * RATE
    t = np.arange(n) / RATE

    def q(f):
        return round(f * T) / T

    rumble = noise_loop(rng, n, 90) * (0.7 + 0.3 * np.sin(2 * np.pi * t / 16) ** 2)
    drone = sum(a * np.sin(2 * np.pi * q(f) * t + rng.uniform(0, 6.3)) for f, a in ((36.0, 0.6), (54.0, 0.35), (72.5, 0.2)))
    drone *= 0.75 + 0.25 * np.sin(2 * np.pi * t / 8) ** 2
    pump = np.zeros(n)
    k = int(0.9 * RATE)
    u = np.arange(k) / RATE
    beat = np.sin(2 * np.pi * (34 + 20 * np.exp(-u * 8)) * u) * np.exp(-u * 4.5) * np.minimum(1, u / 0.01)
    for j in range(0, n, 4 * RATE):
        end = min(n, j + k)
        pump[j:end] += beat[:end - j]
    sing = np.zeros(n)
    for at, f in ((5.0, 1210.0), (17.5, 980.0), (26.0, 1460.0)):
        k2 = int(3.5 * RATE)
        u2 = np.arange(k2) / RATE
        g = np.sin(2 * np.pi * f * u2 + 0.4 * np.sin(2 * np.pi * 5 * u2)) * np.sin(np.pi * u2 / 3.5) ** 2
        j = int(at * RATE)
        end = min(n, j + k2)
        sing[j:end] += g[:end - j]
    x = 0.5 * rumble + 0.45 * drone + 0.35 * pump + 0.03 * sing
    x = looped(fft_reverb(lowpass(x, 900), 4.0, rng, 0.6, 700, 3.0), n)  # heard through water: dull and close
    save("abyss_hum", x, 0.45)


def abyss_distant():
    rng = np.random.default_rng(3171)
    # A chain settling somewhere above you: links knocking, muffled.
    clinks = np.zeros(int(1.6 * RATE))
    for i in range(7):
        j = int((0.1 + i * 0.19 + 0.05 * rng.random()) * RATE)
        k = int(0.12 * RATE)
        u = np.arange(k) / RATE
        c = (np.sin(2 * np.pi * 620 * u) + 0.6 * np.sin(2 * np.pi * 1530 * u)) * np.exp(-u * 40) * (0.9 ** i)
        clinks[j:j + k] += c[:len(clinks) - j]
    save("abyss_distant_1", fft_reverb(lowpass(clinks, 1400), 3.0, rng, 0.75, 1200, 3.0), 0.45)
    # A long groan of metal under pressure, falling in pitch.
    t = np.arange(int(3.0 * RATE)) / RATE
    f = 90 - 40 * t / 3.0 + 4 * np.sin(2 * np.pi * 2.3 * t)
    phase = 2 * np.pi * np.cumsum(f) / RATE
    groan = (np.sin(phase) + 0.5 * np.sin(2.01 * phase) + 0.25 * np.sin(3.02 * phase)) * np.sin(np.pi * t / 3.0) ** 0.6
    save("abyss_distant_2", fft_reverb(lowpass(groan, 500), 3.0, rng, 0.65, 600, 3.0), 0.55)
    # A ping with nothing sending it: sonar, or something like it.
    t = np.arange(int(2.5 * RATE)) / RATE
    ping = np.sin(2 * np.pi * 1180 * t) * np.exp(-t * 3.2) * np.minimum(1, t / 0.003)
    save("abyss_distant_3", fft_reverb(ping, 4.0, rng, 0.8, 2400, 2.5), 0.35)


def abyss():
    abyss_hum()
    abyss_distant()


if __name__ == "__main__":
    import sys
    if sys.argv[1:] == ["levels"]:
        levels()
    elif sys.argv[1:] == ["rf156"]:
        rf156()
    elif sys.argv[1:] == ["pool"]:
        pool_hum()
    elif sys.argv[1:] == ["polish16"]:
        polish16()
    elif sys.argv[1:] == ["abyss"]:
        abyss()
    else:
        hum()
        distant()
        levels()
        rf156()
        polish16()
