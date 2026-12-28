"""Rebuild the spoken reader lines with the Kokoro neural voice (Apache-2.0).

    pip install kokoro-onnx soundfile praat-parselmouth   # plus ffmpeg
    python tools/generate_voice.py kokoro-v1.0.onnx voices-v1.0.bin [voice] [output dir]

Models: https://github.com/thewh1teagle/kokoro-onnx/releases/tag/model-files-v1.0
The clips are committed, so neither players nor Java builds need any of this.
"""
import subprocess
import sys
import tempfile
from pathlib import Path

import numpy as np
import parselmouth
import soundfile
from kokoro_onnx import Kokoro
from parselmouth.praat import call

SOUNDS = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/accesscontrol/sounds'
# Leading pause keeps clear of the reader's beep; two very short echoes give the machine tone.
EFFECTS = ('silenceremove=start_periods=1:start_threshold=-45dB,adelay=220,aresample=44100,highpass=f=130,'
           'equalizer=f=250:t=q:w=0.8:g=-3,equalizer=f=3000:t=q:w=0.8:g=7,treble=g=4:f=6000,'
           'aecho=0.9:0.9:7|13:0.45|0.28,loudnorm=I=-15:TP=-1.5:LRA=7,aresample=44100')


def raise_mission(sound):
    """Redraw "per-MISSION denied" to climb through "mission", then fall on "denied"."""
    track = sound.to_pitch(.01, 90, 400)
    voiced = [(t, f) for t, f in zip(track.xs(), track.selected_array['frequency']) if f > 0]
    # The voiceless "sh" splits the phrase: "permi" | "(ss)ion denied".
    gap = max(range(1, len(voiced)), key=lambda i: voiced[i][0] - voiced[i - 1][0] if voiced[i][0] < sound.duration * .7 else 0)
    start, mid, resume, end = voiced[0][0], voiced[gap - 1][0], voiced[gap][0], voiced[-1][0]
    base = float(np.median([f for _, f in voiced[:gap]]))
    tail = end - resume
    manipulation = call(sound, 'To Manipulation', .01, 90, 400)
    pitch = call(manipulation, 'Extract pitch tier')
    call(pitch, 'Remove points between', 0, sound.duration)
    for time, ratio in [(start, .94), (start + (mid - start) * .5, .96), (mid, 1.10), (resume, 1.16), (resume + tail * .2, 1.26),
                        (resume + tail * .4, 1.04), (resume + tail * .58, 1.10), (end, .66)]:
        call(pitch, 'Add point', time, base * ratio)
    call([pitch, manipulation], 'Replace pitch tier')
    return call(manipulation, 'Get resynthesis (overlap-add)')


def main(model, voices, voice='af_kore', output=SOUNDS):
    engine = Kokoro(model, voices)
    for name, line, speed in [('voice_welcome', 'Welcome.', .95), ('voice_goodbye', 'Goodbye.', .95),
                              ('voice_allowed', 'Access allowed.', .9), ('voice_denied', 'Permission denied.', .85)]:
        samples, rate = engine.create(line, voice=voice, speed=speed, lang='en-us')
        with tempfile.TemporaryDirectory() as temp:
            path = str(Path(temp) / 'speech.wav')
            soundfile.write(path, samples, rate)
            if name == 'voice_denied': raise_mission(parselmouth.Sound(path)).save(path, 'WAV')
            subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', path, '-af', EFFECTS, '-ac', '1',
                '-c:a', 'libvorbis', '-q:a', '6', str(Path(output) / (name + '.ogg'))], check=True)


if __name__ == '__main__':
    main(*sys.argv[1:])
