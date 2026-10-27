"""Synthesises the Interstice's sounds (Nether/End expansion 4.1, 4.2): the Strands' thrum (a seamless loop the client
sits on the nearest bundle), a Stitch's staple popping out, the tear opening and drawing shut. Low, fibrous and dry;
nothing like the dark between's hush. Deterministic; needs numpy and ffmpeg (libvorbis).
Run from the repo root: python3 tools/gen_interstice_sounds.py"""
import os, subprocess, sys, tempfile, wave
import numpy as np

RATE = 44100
OUT = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/assets/relicforge/sounds/interstice")


def t_of(seconds):
    return np.arange(int(seconds * RATE)) / RATE


def band(x, lo, hi):
    """Band-pass by FFT: keeps lo..hi Hz with soft shoulders."""
    f = np.fft.rfftfreq(len(x), 1 / RATE)
    X = np.fft.rfft(x)
    w = 1 / (1 + ((f - (lo + hi) / 2) / max(1.0, (hi - lo) / 2)) ** 4)
    return np.fft.irfft(X * w, len(x))


def env(t, attack, decay):
    a = np.clip(t / max(attack, 1e-4), 0, 1)
    return a * np.exp(-np.maximum(t - attack, 0) / decay)


def thrum(rng):
    """Eight seconds that loop clean: a low taut drone (every partial a whole number of cycles in the loop), beating
    slowly against itself, with a band of fibre-rasp breathing over it twice a loop."""
    L = 8.0
    t = t_of(L)
    out = np.zeros_like(t)
    for f, a in ((41.0, 1.0), (82.125, 0.55), (123.0, 0.3), (164.25, 0.18), (246.5, 0.08)):
        out += a * np.sin(2 * np.pi * f * t)
    # The beat: amplitude breathing at 0.25 Hz (two whole breaths a loop).
    out *= 0.75 + 0.25 * np.sin(2 * np.pi * 0.25 * t)
    # Rasp: noise made periodic by wrapping (FFT filtering is circular, so the loop point stays seamless).
    rasp = band(rng.standard_normal(len(t)), 180, 900) * (0.5 + 0.5 * np.sin(2 * np.pi * 0.25 * t + 1.2)) ** 2
    out += rasp * 0.35
    return out, False


def stitch_pop(rng):
    """A staple pulled free: a tight pluck of thread with a dry tick on its front."""
    t = t_of(0.35)
    f = 210 * (1 + 0.25 * np.exp(-t / 0.02))
    pluck = np.sin(2 * np.pi * np.cumsum(f) / RATE) * env(t, 0.001, 0.09)
    pluck += 0.4 * np.sin(2 * np.pi * np.cumsum(f * 2.01) / RATE) * env(t, 0.001, 0.05)
    tick = band(rng.standard_normal(len(t)), 1800, 5200) * env(t, 0.0005, 0.006) * 1.4
    fray = band(rng.standard_normal(len(t)), 500, 2400) * env(t, 0.004, 0.04) * 0.5
    return pluck + tick + fray, True


def stitch_open(rng):
    """The tear coming open: cloth ripping, rising, into a low hollow draw of air that rings off."""
    t = t_of(1.8)
    rip_env = np.clip(t / 0.5, 0, 1) * np.exp(-np.maximum(t - 0.55, 0) / 0.12)
    # Ripping: noise broken into fast grains.
    grains = (rng.random(len(t)) < 0.004).astype(float)
    grains = np.convolve(grains, np.exp(-np.arange(300) / 40.0), mode="same")
    rip = band(rng.standard_normal(len(t)) * (0.3 + grains), 700, 3800) * rip_env
    draw = band(rng.standard_normal(len(t)), 60, 260) * env(np.maximum(t - 0.45, 0), 0.25, 0.5) * (t > 0.45) * 2.0
    f = 55 + 25 * np.clip((t - 0.5) / 1.0, 0, 1)
    ring = np.sin(2 * np.pi * np.cumsum(f) / RATE) * env(np.maximum(t - 0.5, 0), 0.08, 0.5) * (t > 0.5) * 0.8
    return rip + draw + ring, True


def stitch_close(rng):
    """The tear drawing shut: a falling zip of thread and a soft knock as it closes."""
    t = t_of(0.9)
    rate = 40 - 30 * np.clip(t / 0.6, 0, 1)
    phase = np.cumsum(rate) / RATE
    teeth = (np.sin(2 * np.pi * phase) > 0.92).astype(float)
    zip_ = band(rng.standard_normal(len(t)) * teeth, 900, 3000) * np.clip(1 - t / 0.65, 0, 1)
    knock = np.sin(2 * np.pi * 70 * t) * env(np.maximum(t - 0.62, 0), 0.002, 0.12) * (t > 0.62) * 1.6
    return zip_ + knock, True


def pulse(rng):
    """A pulse running by on a Strand (design 5.6, step 7): a low swell of air that passes and drops in pitch, with the
    fibre singing taut under it for a moment."""
    t = t_of(2.2)
    swell = np.exp(-((t - 0.9) / 0.38) ** 2)
    air = band(rng.standard_normal(len(t)), 90, 700) * swell * 1.4
    f = 160 - 90 * np.clip(t / 2.0, 0, 1)
    sing = np.sin(2 * np.pi * np.cumsum(f) / RATE) * swell * 0.5
    sing += 0.25 * np.sin(2 * np.pi * np.cumsum(f * 1.5) / RATE) * swell
    return air + sing, True


SOUNDS = {"thrum": thrum, "stitch_pop": stitch_pop, "stitch_open": stitch_open, "stitch_close": stitch_close, "pulse": pulse}


def write(name, x, fade):
    x = x - x.mean()
    if fade:
        tail = int(0.01 * RATE)
        x[-tail:] *= np.linspace(1, 0, tail)
    x = x / max(1e-9, np.abs(x).max()) * 0.85
    pcm = (x * 32767).astype(np.int16)
    with tempfile.TemporaryDirectory() as d:
        wav = os.path.join(d, name + ".wav")
        with wave.open(wav, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(RATE)
            w.writeframes(pcm.tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-c:a", "libvorbis", "-q:a", "4",
                        os.path.join(OUT, name + ".ogg")], check=True)


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    only = set(sys.argv[1:])
    for i, (name, fn) in enumerate(SOUNDS.items()):
        if only and name not in only: continue
        x, fade = fn(np.random.default_rng(4100 + i * 13))
        write(name, x, fade)
    print("wrote", len(SOUNDS), "sounds to", os.path.normpath(OUT))
