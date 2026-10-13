"""Synthesises the mod's dimension music (polish package 14): until now every one of our dimensions played the
overworld's calm C418 tracks. Each biome now names its own music with replace_current_music, so the overworld's
music stops on the way in and one of these plays now and then instead (long gaps, like vanilla):

  backrooms_hold         Level 0 and the office-like levels: hold music on a worn tape, playing to nobody in
                         another room. Four soft chords, an electric piano tune that comes round twice, and on
                         the third time it gives up halfway and the tape runs down.
  backrooms_fluorescent  the same levels: almost nothing. A slow pad in B minor under the lights and a music box
                         note now and then, a few of them slightly out of tune.
  pool_drift             the Pool Rooms: glass notes falling into a huge tiled hall, only D, F, A, C and E, so
                         they sit on either chord of the Pool Rooms' own hum.
  annex_breach           the Annex: a low C drone that opens and closes, brass-like clusters swelling in, the
                         Blight's heartbeat, metal singing as it bends.
  annex_lattice          the Annex: a C/D flat ostinato under irregular metallic pings, building, then cut off.
  pocket_between         the pocket (folds, Holds, Crucibles, the Underbelly, banishment): a suspended Lydian pad
                         and far-off glass. Uneasy, never hostile, so a fold doesn't feel like a boss room.
  travel_home            not music: the sting when a player comes back out of one of our dimensions (an airy
                         swell, a pressure "whump", a soft major bloom).

Deterministic. Needs numpy and ffmpeg (libvorbis): python3 tools/gen_dimension_music.py [name ...]"""
import os, subprocess, sys, tempfile, wave
import numpy as np

RATE = 44100
ROOT = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/assets/relicforge/sounds")


# ---- plumbing ----------------------------------------------------------------------------------------

def m2f(m):
    return 440.0 * 2 ** ((m - 69) / 12)


def filt(x, lo=None, hi=None, order=2):
    """Zero-phase Butterworth-shaped filter done in the frequency domain (x: one channel or (2, n))."""
    n = x.shape[-1]
    size = 1 << (n + RATE - 1).bit_length()
    f = np.fft.rfftfreq(size, 1 / RATE)
    h = np.ones_like(f)
    if hi:
        h /= np.sqrt(1 + (f / hi) ** (2 * order))
    if lo:
        h /= np.sqrt(1 + (lo / np.maximum(f, 1e-3)) ** (2 * order))
    return np.fft.irfft(np.fft.rfft(x, size) * h, size)[..., :n]


def conv(x, ir):
    m = len(x) + len(ir) - 1
    size = 1 << (m - 1).bit_length()
    return np.fft.irfft(np.fft.rfft(x, size) * np.fft.rfft(ir, size), size)[:m]


def reverb(st, seconds, wet, seed, bright=3500, predelay=0.02):
    """A stereo hall: decaying noise tails, a different one per side, a few early reflections. Keeps the length
    plus the tail."""
    rng = np.random.default_rng(seed)
    n = int(seconds * RATE)
    t = np.arange(n) / RATE
    out = np.zeros((2, st.shape[1] + n + int(predelay * RATE)))
    for c in range(2):
        ir = rng.standard_normal(n) * np.exp(-t * 6.9 / seconds)
        ir = filt(ir, 80, bright)
        ir = np.concatenate([np.zeros(int(predelay * RATE)), ir])
        for _ in range(5):  # early reflections
            j = rng.integers(int(0.004 * RATE), int(0.06 * RATE))
            ir[j] += rng.uniform(-0.6, 0.6) * np.abs(ir).max()
        ir /= np.sqrt((ir ** 2).sum())
        tail = conv(st[c], ir)
        out[c, :len(tail)] += tail * wet
        out[c, :st.shape[1]] += st[c] * (1 - wet)
    return out


def pan(sig, p):
    """Equal-power: p from -1 (left) to 1 (right)."""
    a = (p + 1) * np.pi / 4
    return np.stack([sig * np.cos(a), sig * np.sin(a)])


def place(buf, sig, at, p=0.0):
    j = int(at * RATE)
    if j >= buf.shape[1]:
        return
    s = pan(sig, p)
    end = min(buf.shape[1], j + s.shape[1])
    buf[:, j:end] += s[:, :end - j]


def env(n, attack, release, hold=None):
    t = np.arange(n) / RATE
    e = np.minimum(1, t / max(attack, 1e-4))
    r = np.clip((n / RATE - t) / max(release, 1e-4), 0, 1)
    return e * r


def warp(st, rate):
    """Plays a stereo buffer back at a varying speed (rate per output sample): tape wow, flutter, a run-down."""
    pos = np.cumsum(rate) - rate[0]
    idx = np.arange(st.shape[1])
    return np.stack([np.interp(pos, idx, st[c], right=0.0) for c in range(2)])


def save(name, st, rms_db=-20.0, peak=0.89, mono=False):
    """Levels every piece to the same loudness (RMS), then gently limits the peaks."""
    if st.ndim == 1:
        st = np.stack([st, st])
    st = st - st.mean(axis=1, keepdims=True)
    rms = np.sqrt((st ** 2).mean())
    st = st * (10 ** (rms_db / 20) / (rms + 1e-12))
    st = np.tanh(st / peak) * peak  # soft knee: only the loudest moments are touched
    loud = np.nonzero(np.abs(st).max(axis=0) > 10 ** (-66 / 20))[0]  # trim the silent end of the reverb's tail
    end = min(st.shape[1], loud[-1] + int(0.3 * RATE)) if len(loud) else st.shape[1]
    st = st[:, :end] * np.clip((end - np.arange(end)) / (0.3 * RATE), 0, 1)
    path = os.path.join(ROOT, name + ".ogg")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    ch = 1 if mono else 2
    data = st.mean(axis=0) if mono else st.T.reshape(-1)
    with tempfile.TemporaryDirectory() as tmp:
        wav = os.path.join(tmp, "x.wav")
        with wave.open(wav, "wb") as w:
            w.setnchannels(ch)
            w.setsampwidth(2)
            w.setframerate(RATE)
            w.writeframes((np.clip(data, -1, 1) * 32767).astype("<i2").tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-c:a", "libvorbis", "-q:a", "4", path], check=True)
    print(name, "%.1fs" % (st.shape[1] / RATE))


# ---- instruments -------------------------------------------------------------------------------------

def epiano(f, dur, vel=1.0):
    """A soft electric piano: a two-operator FM tine whose brightness falls away as it rings."""
    n = int((dur + 1.2) * RATE)
    t = np.arange(n) / RATE
    index = 1.4 * np.exp(-t * 3.0) + 0.15
    x = np.sin(2 * np.pi * f * t + index * np.sin(2 * np.pi * f * t))
    x += 0.12 * np.sin(2 * np.pi * 7.1 * f * t) * np.exp(-t * 40)  # the tine's tick
    a = np.exp(-t * (1.1 + f / 900)) * np.minimum(1, t / 0.004)
    a *= np.clip((dur + 1.2 - t) / 1.2, 0, 1) ** 2  # the damper
    return vel * x * a


def bell(f, dur, vel=1.0, glass=False):
    """Inharmonic struck metal (or glass, with fewer and purer partials)."""
    n = int(dur * RATE)
    t = np.arange(n) / RATE
    parts = ((1, 1.0, 1.0), (2.0, 0.35, 1.6), (3.0, 0.12, 2.5)) if glass else \
        ((1, 1.0, 1.0), (2.0, 0.5, 1.4), (2.76, 0.35, 2.2), (5.4, 0.18, 3.5), (8.93, 0.08, 5.0))
    x = np.zeros(n)
    for r, a, d in parts:
        x += a * np.sin(2 * np.pi * f * r * t) * np.exp(-t * d * (1.6 if glass else 1.2))
    return vel * x * np.minimum(1, t / 0.002)


def saw(f, t, top=3000):
    """A band-limited saw (additive), its top harmonics rolled off."""
    x = np.zeros_like(t)
    k = 1
    while k * f < top and k < 60:
        x += np.sin(2 * np.pi * k * f * t) / k * (1 - k * f / top)
        k += 1
    return x


def pad(freqs, dur, attack, release, rng, top=1800, detune=0.004, voices=3):
    n = int(dur * RATE)
    t = np.arange(n) / RATE
    x = np.zeros(n)
    for f in freqs:
        for v in range(voices):
            d = 1 + detune * (v - (voices - 1) / 2)
            x += saw(f * d, t + rng.uniform(0, 1), top) / voices
    return x * env(n, attack, release)


def thud(rng, length, cutoff, f=50):
    n = int(length * RATE)
    t = np.arange(n) / RATE
    x = rng.standard_normal(n) * np.exp(-t * 35) * 0.5 + np.sin(2 * np.pi * f * t * (1 + 0.6 * np.exp(-t * 20))) * np.exp(-t * 9)
    return filt(x, None, cutoff)


# ---- the pieces --------------------------------------------------------------------------------------

def backrooms_hold():
    rng = np.random.default_rng(14_01)
    beat = 60 / 66
    bar = 4 * beat
    chords = ((51, 55, 58, 62), (48, 51, 55, 58, 62), (44, 48, 51, 55), (46, 51, 53, 56))  # Ebmaj7 Cm9 Abmaj7 Bb7sus
    bass = (39, 36, 32, 34)
    phrase = [  # (bar, beat, midi, beats)
        (0, 0, 67, 1.5), (0, 1.5, 70, .5), (0, 2, 74, 2),
        (1, 0, 75, 1), (1, 1, 74, 1), (1, 2, 70, 2),
        (2, 0, 72, 1.5), (2, 1.5, 70, .5), (2, 2, 67, 1), (2, 3, 63, 1),
        (3, 0, 65, 3),
        (4, 0, 67, 1.5), (4, 1.5, 70, .5), (4, 2, 74, 1.5), (4, 3.5, 75, .5),
        (5, 0, 77, 1), (5, 1, 75, 1), (5, 2, 74, 1), (5, 3, 70, 1),
        (6, 0, 72, 2), (6, 2, 70, 1), (6, 3, 68, 1),
        (7, 0, 67, 4)]
    bars = 24
    total = bars * bar + 7
    buf = np.zeros((2, int(total * RATE)))
    for b in range(bars):
        c = b % 4
        fade = 1.0 if b < 21 else (24 - b) / 4
        for k, m in enumerate(chords[c]):  # soft stabs on 1 and 3, a little strummed
            for beat_at, v in ((0, 0.32), (2, 0.22)):
                place(buf, epiano(m2f(m), beat * 1.7, v * fade), b * bar + beat_at * beat + k * 0.012, -0.3 + 0.15 * k)
        place(buf, epiano(m2f(bass[c]), bar * 0.9, 0.55 * fade), b * bar, 0.0)
    for start, cut in ((4, None), (12, None), (20, 1.5)):  # twice through, then it gives up halfway
        for (pb, pbeat, m, length) in phrase:
            if cut is not None and pb + pbeat / 4 > cut:
                break
            sig = epiano(m2f(m), length * beat, 0.42) + 0.25 * bell(m2f(m), length * beat + 1.2, 0.18)
            place(buf, sig, (start + pb) * bar + pbeat * beat, 0.25)
    # Worn tape: wow and flutter, a darker top, hiss, two dropouts, then the transport runs down.
    t = np.arange(buf.shape[1]) / RATE
    rate = 1 + 0.0035 * np.sin(2 * np.pi * 0.45 * t) + 0.0012 * np.sin(2 * np.pi * 0.13 * t + 1) + 0.0007 * np.sin(2 * np.pi * 6.3 * t)
    stop = (bars - 1.5) * bar
    rate *= np.clip(1 - (t - stop) / 3.0, 0, 1) ** 1.5 * (t > stop) + (t <= stop)
    buf = warp(buf, np.maximum(rate, 0))
    for at in (33.0, 61.5):
        j, k = int(at * RATE), int(0.45 * RATE)
        buf[:, j:j + k] *= 1 - 0.6 * np.sin(np.pi * np.arange(k) / k)
    buf = filt(buf, 140, 2800)
    hiss = filt(rng.standard_normal(buf.shape), 3000, 9000) * 0.012 * (t <= stop + 3)[None, :]
    buf = buf + hiss
    buf = reverb(buf, 2.4, 0.4, 14_011, 2200)  # it's playing in some other room
    save("music/backrooms_hold", buf)


def backrooms_fluorescent():
    rng = np.random.default_rng(14_02)
    total = 84
    buf = np.zeros((2, int(total * RATE)))
    chords = ((47, 54, 61, 62), (43, 50, 54, 59), (40, 47, 54, 55, 62), (42, 47, 49, 54))  # Bm(add9) Gmaj7 Em9 F#sus4
    for i, ch in enumerate(chords * 2):
        if i * 10 >= total - 12:
            break
        p = pad([m2f(m) for m in ch], 14, 5, 6, rng, top=900, detune=0.003)
        place(buf, filt(p, 60, 700) * 0.22, i * 10, 0.0)
    place(buf, np.sin(2 * np.pi * m2f(35) * np.arange(int(78 * RATE)) / RATE) * env(int(78 * RATE), 8, 12) * 0.12, 0)
    notes = (78, 74, 71, 73, 69, 66, 71, 74, 76, 73, 78, 71, 69, 74)
    at = 6.0
    for i, m in enumerate(notes):
        cents = -18 if i in (4, 9, 12) else 0  # a few of them slightly flat, like a tired music box
        f = m2f(m) * 2 ** (cents / 1200)
        place(buf, bell(f, 5.0, 0.28, glass=True), at, rng.uniform(-0.6, 0.6))
        at += rng.uniform(2.6, 5.4)
        if at > total - 12:
            break
    place(buf, bell(m2f(71), 7.0, 0.3, glass=True), total - 10, 0.0)  # the last one, alone
    buf = reverb(buf, 4.5, 0.6, 14_021, 3000)
    save("music/backrooms_fluorescent", buf, rms_db=-22)


def pool_drift():
    rng = np.random.default_rng(14_03)
    total = 92
    buf = np.zeros((2, int(total * RATE)))
    low = pad([m2f(38), m2f(45)], 80, 10, 14, rng, top=500, detune=0.002)
    place(buf, filt(low, 40, 300) * 0.25, 2)
    pitches = (74, 77, 81, 84, 86, 88, 89, 93, 72, 69)  # D F A C E, nothing that fights either of the hum's chords
    at = 3.0
    while at < total - 10:
        m = pitches[rng.integers(len(pitches))]
        place(buf, bell(m2f(m), 6.0, rng.uniform(0.18, 0.3), glass=True), at, rng.uniform(-0.8, 0.8))
        if rng.random() < 0.35:  # sometimes a second drop answers a fifth below
            place(buf, bell(m2f(m - 7), 6.0, 0.14, glass=True), at + rng.uniform(0.4, 0.9), rng.uniform(-0.8, 0.8))
        at += rng.uniform(1.8, 4.6)
    buf = reverb(buf, 7.0, 0.75, 14_031, 4000, 0.04)  # tile, and a lot of it
    save("music/pool_drift", buf, rms_db=-23)


def annex_breach():
    rng = np.random.default_rng(14_04)
    total = 104
    n = int(total * RATE)
    t = np.arange(n) / RATE
    buf = np.zeros((2, n))
    # The drone: low C, its filter slowly opening and closing (done as a crossfade of a dark and a bright copy).
    drone = saw(32.70, t, 1200) + 0.7 * saw(65.41 * 1.002, t, 1200)
    dark, bright = filt(drone, 25, 140), filt(drone, 25, 700)
    open_ = 0.5 - 0.5 * np.cos(2 * np.pi * t / 52)
    d = (dark * (1 - open_) + bright * open_) * env(n, 10, 12) * 0.5
    buf += pan(d, 0)
    for at, ch in ((10, (48, 49, 55)), (28, (42, 48, 49)), (50, (47, 48, 54, 55)), (70, (36, 42, 43, 49))):  # clusters
        p = pad([m2f(m) for m in ch], 14, 5, 6, rng, top=1400, detune=0.006, voices=4)
        place(buf, filt(p, 70, 900) * 0.3, at, rng.uniform(-0.4, 0.4))
    beat = 1.8  # the Blight's heartbeat, from the middle on
    k = 40.0
    while k < 88:
        for off, v in ((0, 1.0), (0.26, 0.7)):
            place(buf, thud(rng, 0.7, 160, 46) * 0.55 * v * min(1, (k - 40) / 12), k + off, 0)
        k += beat
    for at, f0 in ((22, 1120), (60, 940), (86, 1250)):  # metal singing as it bends
        ln = 7.0
        m = int(ln * RATE)
        u = np.arange(m) / RATE
        glide = 1 - 0.06 * u / ln
        x = sum(a * np.sin(2 * np.pi * np.cumsum(f0 * r * glide * (1 + 0.003 * np.sin(2 * np.pi * 5.5 * u))) / RATE)
                for r, a in ((1, 1.0), (1.47, 0.6), (2.13, 0.4), (3.41, 0.2)))
        place(buf, x * env(m, 2.5, 3.5) * 0.08, at, rng.uniform(-0.7, 0.7))
    place(buf, thud(rng, 3.0, 120, 34) * 0.9, 95, 0)  # one last, deep
    buf = reverb(buf, 5.0, 0.5, 14_041, 2400, 0.05)
    save("music/annex_breach", buf)


def annex_lattice():
    rng = np.random.default_rng(14_05)
    total = 88
    n = int(total * RATE)
    buf = np.zeros((2, n))
    beat = 0.75
    six = beat / 4
    pattern = (0, 3, 5, 8, 11, 12, 14)  # seven pings in sixteen steps, never quite even
    pitch = (1046.5, 1244.5, 932.3, 1396.9, 1108.7, 830.6, 1244.5)
    for bar in range(int((total - 8) / (4 * beat))):
        at = bar * 4 * beat
        if 75 <= at < 77:
            continue  # the cut
        # The ostinato: C, then D flat, plucked and dark.
        if 10 <= at < 75:
            for i, m in enumerate((36, 36, 37, 36)):
                u = np.arange(int(beat * 1.5 * RATE)) / RATE
                pl = filt(saw(m2f(m), u, 1500) * np.exp(-u * 4), 30, 450 + 300 * min(1, (at - 10) / 50))
                place(buf, pl * 0.5, at + i * beat, -0.1)
        layers = 1 if at < 55 else 2
        for layer in range(layers):
            for j, step in enumerate(pattern):
                f = pitch[(j + bar + layer * 3) % 7] * (2 if layer else 1)
                v = 0.11 * (0.6 if layer else 1) * (0.7 + 0.3 * rng.random())
                place(buf, bell(f, 1.6, v), at + step * six + layer * six * 2, rng.uniform(-0.9, 0.9))
    t = np.arange(n) / RATE
    swell = saw(m2f(24), t, 400) * (np.clip((t - 30) / 40, 0, 1) ** 2) * (t < 75)
    buf += pan(filt(swell, 20, 160) * 0.35, 0)
    rev = filt(rng.standard_normal(int(2.0 * RATE)), 300, 4000) * np.linspace(0, 1, int(2.0 * RATE)) ** 3  # a reversed swell into the cut
    place(buf, rev * 0.12, 73.0, 0)
    place(buf, bell(1046.5, 6.0, 0.25), 77.5, 0)  # and after it, one ping
    buf = reverb(buf, 3.2, 0.45, 14_051, 3500)
    save("music/annex_lattice", buf, rms_db=-21)


def pocket_between():
    rng = np.random.default_rng(14_06)
    total = 74
    buf = np.zeros((2, int(total * RATE)))
    chords = ((41, 48, 52, 57, 59), (38, 45, 53, 57, 64), (41, 48, 52, 55, 59), (36, 43, 52, 59, 62))  # Fmaj7#11 Dm9 F6/9#11 Cmaj9
    for i, ch in enumerate(chords * 2):
        at = i * 8.5
        if at > total - 14:
            break
        n = int(12 * RATE)
        u = np.arange(n) / RATE
        x = sum(np.sin(2 * np.pi * m2f(m) * u) + 0.25 * np.sin(2 * np.pi * 2 * m2f(m) * 1.001 * u) for m in ch)
        place(buf, x * env(n, 4, 5) * 0.08, at, 0)
    at = 5.0
    glass = (84, 88, 91, 83, 79, 86, 88, 95)
    while at < total - 10:
        place(buf, bell(m2f(glass[rng.integers(len(glass))]), 5.0, 0.16, glass=True), at, rng.uniform(-0.9, 0.9))
        at += rng.uniform(3.0, 7.0)
    buf = reverb(buf, 6.0, 0.65, 14_061, 5000, 0.03)
    save("music/pocket_between", buf, rms_db=-24)


def travel_home():
    rng = np.random.default_rng(14_07)
    total = 3.2
    buf = np.zeros((2, int(total * RATE)))
    k = int(0.9 * RATE)
    u = np.arange(k) / RATE
    air = rng.standard_normal(k) * (u / 0.9) ** 2.5
    air = filt(air, 400, 2500)
    place(buf, air * 0.35, 0, 0)
    place(buf, thud(rng, 1.2, 140, 40) * 0.8, 0.88, 0)  # the pressure evening out
    for i, m in enumerate((67, 71, 74, 79)):  # G major, opening up
        place(buf, bell(m2f(m), 2.4, 0.18, glass=True), 0.9 + i * 0.05, -0.5 + i * 0.33)
    buf = reverb(buf, 1.6, 0.35, 14_071, 6000)
    save("travel/home", buf, rms_db=-17, mono=True)


PIECES = {f.__name__: f for f in (backrooms_hold, backrooms_fluorescent, pool_drift, annex_breach, annex_lattice,
                                  pocket_between, travel_home)}

if __name__ == "__main__":
    for name in sys.argv[1:] or PIECES:
        PIECES[name]()
