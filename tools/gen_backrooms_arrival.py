"""Synthesises the sting for falling into the Backrooms (rf318), sounds/backrooms/arrival.ogg: air sucked
through a wall, the dull thump of coming out the other side, a ringing in the ears, and then the fluorescent
hum of Level 0 swelling up around you with one stutter of a tube. About three seconds, played only to the one
who fell in. Deterministic. Needs numpy and ffmpeg (libvorbis): python3 tools/gen_backrooms_arrival.py"""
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


def env(t, attack, decay):
    return (1 - np.exp(-t / attack)) * np.exp(-t / decay)


def arrival():
    rng = np.random.default_rng(296)
    n = int(3.2 * RATE)
    t = np.arange(n) / RATE
    x = np.zeros(n)
    hit = int(0.42 * RATE)

    # The suck: muffled noise swelling up to the moment you're through, then cut dead.
    suck = lowpass(rng.standard_normal(hit), 700) * (np.linspace(0, 1, hit) ** 3)
    x[:hit] += suck * 1.6

    # The thump: a low sine falling from 85 to 32 Hz, with a short burst of carpet-and-drywall noise.
    th = t[: n - hit]
    f = 32 + 53 * np.exp(-th / 0.08)
    thump = np.sin(2 * np.pi * np.cumsum(f) / RATE) * env(th, 0.004, 0.32)
    dust = lowpass(rng.standard_normal(len(th)), 420) * env(th, 0.002, 0.09) * 2.2
    x[hit:] += thump * 1.4 + dust

    # Ringing ears: a thin tone that fades as the room comes back.
    ring = np.sin(2 * np.pi * 3150 * th) * env(th, 0.05, 0.9) * 0.035
    x[hit:] += ring

    # The hum swells up round you: 120 Hz ballast and its harmonics with a faint buzz.
    hum = np.zeros(len(th))
    for k, a in [(1, 1.0), (2, 0.45), (3, 0.3), (4, 0.12), (6, 0.06)]:
        hum += a * np.sin(2 * np.pi * 120 * k * th + k)
    hum += lowpass(rng.standard_normal(len(th)), 2400) * 0.08
    swell = np.clip((th - 0.15) / 1.6, 0, 1) ** 1.5
    # One stutter of a tube: the hum drops out for a few frames, twice, with a tick.
    for at, dur in [(1.05, 0.05), (1.16, 0.03)]:
        i0, i1 = int(at * RATE), int((at + dur) * RATE)
        swell[i0:i1] *= 0.15
        tick = np.zeros(len(th))
        tick[i0:i0 + 200] = rng.standard_normal(200) * np.exp(-np.arange(200) / 40)
        hum += tick * 0.8
    fade = np.clip((th[-1] - th) / 0.5, 0, 1)
    x[hit:] += hum * swell * fade * 0.22
    return x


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


if __name__ == "__main__":
    save("arrival", arrival(), 0.8)
