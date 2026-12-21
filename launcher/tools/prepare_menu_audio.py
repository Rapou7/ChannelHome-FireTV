"""Rebuild ChannelHome audio from locally supplied sound effects and menu MP3.
Requires numpy and ffmpeg. Run from the launcher directory.
"""
from pathlib import Path
import io
import subprocess
import wave
import zipfile

import numpy as np

raw = Path("app/src/localAudio/res/raw")
raw.mkdir(parents=True, exist_ok=True)
downloads = Path.home() / "Downloads"
archive = zipfile.ZipFile(downloads / "Wii - Wii Menu - Miscellaneous - Sound Effects.zip")
rate = 48000


def decode(data, hz):
    pcm = subprocess.check_output(["ffmpeg", "-v", "error", "-i", "pipe:0",
                                   "-ar", str(hz), "-ac", "2", "-f", "f32le", "-"], input=data)
    return np.frombuffer(pcm, dtype="<f4").reshape(-1, 2).copy()


def sample(name):
    data = archive.read("Wii BIOS/" + name + ".wav")
    pcm = decode(data, rate)
    if wave.open(io.BytesIO(data)).getnchannels() == 1:
        pcm *= np.sqrt(2)  # compensate ffmpeg's mono-to-stereo center pan
    return pcm


def save(name, pcm, release_ms):
    # Leave 1 dB sample headroom and soften hard sample ends.
    n = round(release_ms * rate / 1000)
    pcm[-n:] *= np.cos(np.linspace(0, np.pi / 2, n))[:, None] ** 2
    pcm *= min(1, .89 / np.max(np.abs(pcm)))
    with wave.open(str(raw / ("ch_" + name + ".wav")), "wb") as out:
        out.setparams((2, 2, rate, 0, "NONE", "NONE"))
        out.writeframes(np.rint(pcm * 32767).astype("<i2").tobytes())


# WIPL_SE_CH_TARGETTING / BT_TARGETTING share a two-note sequence.
# Bank programs 1 and 8 map to waves 3 and 4, one tick apart (48 PPQN at 120 BPM).
a = sample("Home Button/Sample_0003")
b = sample("Home Button/Sample_0004")
tick = round(rate / 96)
hover = np.zeros((tick + len(b), 2))
hover[:len(a)] += a * (90 / 127) ** 2
hover[tick:] += b * (120 / 127) ** 2
save("hover", hover, 1)
(raw / "ch_start.wav").write_bytes(archive.read("Wii BIOS/WII-START.wav"))
save("decide", sample("Home Button/Sample_0005"), 65)
save("balloon", sample("Sample_0003"), 12)
save("click", sample("Sample_0002"), 2)
save("preview", sample("Sample_0000"), 9)
save("returning", sample("Sample_0001"), 5)
save("page", sample("WSD-SELECT"), 8)

# Match eleven repeats of the backing pattern, then overlap the intro and outro
# at their measured sample offset. The file boundary falls inside continuous music.
hz = 44100
music = decode((downloads / "wii main menu.mp3").read_bytes(), hz)
length = round(11 * 33.690625 * hz) + 394
fade = round(5.2 * hz)
assert len(music) > length + fade
t = np.linspace(0, np.pi/2, fade)[:, None]
music[:fade] = music[length:length+fade] * np.cos(t) + music[:fade] * np.sin(t)
music = music[:length]
music *= min(1, .91 / np.max(np.abs(music)))
subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(hz),
                "-ac", "2", "-i", "-", "-c:a", "libvorbis", "-q:a", "4",
                str(raw / "wii_bgm.ogg")], input=music.tobytes(), check=True)
