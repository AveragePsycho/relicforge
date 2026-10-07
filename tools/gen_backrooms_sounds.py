"""Synthesises the Backrooms' sounds (rf136): the fluorescent hum that fills Level 0 (a seamless 8 s loop:
120 Hz ballast hum and its harmonics, a faint electrical buzz, a slow swell, room tone) and three distant
noises (a far-off thud, footsteps somewhere else, a door closing a long way away), all heard through a lot
of carpet and drywall. Deterministic. Needs numpy and ffmpeg (libvorbis): python3 tools/gen_backrooms_sounds.py"""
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


if __name__ == "__main__":
    hum()
    distant()
