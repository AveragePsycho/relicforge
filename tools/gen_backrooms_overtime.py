"""Synthesises the Backrooms' Lights out sting (rf473), sounds/backrooms/lights_out.ogg: the fluorescent hum all round
you sags and dies like a power cut, a relay clunks somewhere in the ceiling, and a long low note swells up out of the
quiet and doesn't quite resolve. About six seconds, played once to the one whose Overtime reached Lights out. No words,
no banner: this is the whole tell. Deterministic. Needs numpy and ffmpeg (libvorbis): python3 tools/gen_backrooms_overtime.py"""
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


def lights_out():
    rng = np.random.default_rng(473)
    n = int(6.2 * RATE)
    t = np.arange(n) / RATE
    x = np.zeros(n)

    # The hum sags: 120 Hz ballast and harmonics, its pitch falling away as the power goes, then gone.
    die = 1.6
    f = 120 * np.where(t < die, 1 - 0.55 * (t / die) ** 2, 0.45)
    phase = 2 * np.pi * np.cumsum(f) / RATE
    hum = np.zeros(n)
    for k, a in [(1, 1.0), (2, 0.45), (3, 0.3), (4, 0.12), (6, 0.06)]:
        hum += a * np.sin(k * phase + k)
    hum += lowpass(rng.standard_normal(n), 2400) * 0.08
    level = np.clip(1 - t / die, 0, 1) ** 0.7
    # A last stutter just before it goes.
    for at, dur in [(1.1, 0.04), (1.3, 0.06)]:
        level[int(at * RATE):int((at + dur) * RATE)] *= 0.1
    x += hum * level * 0.25

    # The relay: a dull clunk in the ceiling as the last tube goes.
    at = int(die * RATE)
    m = n - at
    tt = t[:m]
    clunk = np.sin(2 * np.pi * (60 + 90 * np.exp(-tt / 0.02)) * tt) * np.exp(-tt / 0.08)
    clunk += lowpass(rng.standard_normal(m), 900) * np.exp(-tt / 0.03) * 1.5
    x[at:] += clunk * 0.6

    # The note: A1 with a soft fifth and a slow beat between two detuned voices, swelling then sinking.
    start = int(2.0 * RATE)
    m = n - start
    tt = t[:m]
    swell = np.clip(tt / 1.8, 0, 1) ** 2 * np.clip((tt[-1] - tt) / 2.2, 0, 1)
    note = np.sin(2 * np.pi * 55 * tt) + 0.9 * np.sin(2 * np.pi * 55.6 * tt + 1.3)
    note += 0.35 * np.sin(2 * np.pi * 82.4 * tt) + 0.15 * np.sin(2 * np.pi * 110 * tt + 0.4)
    x[start:] += note * swell * 0.3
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
    save("lights_out", lights_out(), 0.8)
