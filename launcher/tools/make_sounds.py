"""Generate ChannelHome's original public sound pack. Run from launcher with Python 3 and FFmpeg."""
from array import array
from math import cos, exp, pi, sin, tau
from pathlib import Path
from random import Random
import subprocess
import sys
import wave

out = Path("app/src/main/res/raw")
out.mkdir(parents=True, exist_ok=True)
rate = 32000


def pcm(samples):
    result = array("h", (round(32767 * max(-1, min(1, x))) for x in samples))
    if sys.byteorder != "little":
        result.byteswap()
    return result.tobytes()


def sound(name, duration, signal, peak):
    samples = [signal(i / rate) * min(1, (duration - i/rate) * 90)
               for i in range(round(duration * rate))]
    gain = peak / max(map(abs, samples))
    with wave.open(str(out / ("ch_" + name + ".wav")), "wb") as file:
        file.setparams((1, 2, rate, 0, "NONE", "NONE"))
        file.writeframes(pcm(gain * x for x in samples))


def note(t, freq, decay, attack=.002):
    if t <= 0:
        return 0
    phase = tau * t * freq
    return min(t / attack, 1) * exp(-t / decay) * (sin(phase) + .16*sin(phase*2.01))


def chord(notes, delay, decay):
    return lambda t: sum(note(t - i*delay, hz, decay) for i, hz in enumerate(notes))


sound("hover", .055, chord([1570, 2110], .01, .007), .31)
sound("click", .085, chord([930, 1860], .003, .014), .67)
sound("balloon", .21, lambda t: note(t, 360 + 500*t, .062, .01), .86)
sound("decide", .97, chord([622.25, 932.33, 1244.51], .051, .19), .82)
sound("start", 2.8, chord([311.13, 466.16, 587.33, 830.61, 932.33], .134, .50), .72)
rng = Random(31)
for name, duration, direction in [("page", .29, 1), ("preview", .4, 1), ("returning", .33, -1)]:
    def sweep(t):
        u = t / duration
        f = 280 + (u if direction > 0 else 1-u) * 360
        return sin(pi * u)**2 * (rng.uniform(-1, 1) + .38 * sin(tau * t * f))
    sound(name, duration, sweep, .47)

# Six-second pads start four seconds apart. The last pad wraps to the beginning.
length = 32 * rate
music = [0.] * length
for i, root in enumerate([155.56, 233.08, 196, 174.61, 155.56, 130.81, 146.83, 116.54]):
    for k in range(rate * 6):
        t = k / rate
        pad = sum(sin(tau*t*root*r) for r in (1, 1.5, 2.5)) * sin(pi*t/6)**2
        bell = note(t-.73, root*4, .45, .012) + .45*note(t-2.27, root*3, .64, .014)
        music[(i*4*rate+k) % length] += .092*pad + .13*bell
subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "s16le", "-ar", str(rate),
                "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "4",
                str(out/"wii_bgm.ogg")], input=pcm(music), check=True)
