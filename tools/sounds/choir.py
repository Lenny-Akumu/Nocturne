#!/usr/bin/env python3
"""Synthesises choir.wav: a short "aah" choir chord for the Christian Edition startup. Run, then embed.py."""
import os, wave
import numpy as np

SR, DUR = 22050, 3.0
rng = np.random.default_rng(7)
t = np.arange(int(SR * DUR)) / SR
# "aah" formants (Hz, width, gain)
FORMANTS = [(760, 130, 1.0), (1150, 160, 0.55), (2600, 260, 0.22), (3300, 320, 0.12)]

def voice(f0, start, gain):
    vib = 1 + 0.006 * np.sin(2 * np.pi * (5.0 + rng.random()) * t + rng.random() * 6.28) * np.clip((t - start - 0.4) / 0.6, 0, 1)
    drift = 1 + (rng.random() - 0.5) * 0.009
    phase = 2 * np.pi * np.cumsum(f0 * drift * vib) / SR
    out = np.zeros_like(t)
    for k in range(1, int(4200 / f0) + 1):
        fk = f0 * k
        amp = sum(g * np.exp(-((fk - c) / w) ** 2) for c, w, g in FORMANTS) + 0.04
        out += amp / k ** 0.7 * np.sin(k * phase + rng.random() * 6.28)
    env = np.clip((t - start) / 0.75, 0, 1)
    env = np.sin(env * np.pi / 2) ** 2 * np.clip((DUR - 0.25 - t) / 1.1, 0, 1)
    return out * env * gain

notes = [(146.83, 0.00, 0.9), (220.00, 0.05, 0.8), (293.66, 0.10, 1.0), (369.99, 0.18, 0.8), (440.00, 0.22, 0.75), (587.33, 0.35, 0.55), (739.99, 0.6, 0.3)]
mix = np.zeros_like(t)
for f, st, g in notes:
    for _ in range(5):
        mix += voice(f * 2 ** ((rng.random() - 0.5) * 0.012), st + rng.random() * 0.08, g)
breath = np.convolve(rng.standard_normal(len(t)), np.hanning(9) / 9, 'same') * 0.02 * np.clip(t / 0.8, 0, 1) * np.clip((DUR - 0.3 - t), 0, 1)
mix += breath * np.abs(mix).max() * 0.0 + breath

# cathedral reverb
n = int(SR * 2.2)
ir = rng.standard_normal(n) * np.exp(-np.arange(n) / SR * 3.2)
ir[0] = 6.0
size = 1 << int(np.ceil(np.log2(len(mix) + n)))
wet = np.fft.irfft(np.fft.rfft(mix, size) * np.fft.rfft(ir, size), size)[:len(mix)]
out = mix / np.abs(mix).max() * 0.55 + wet / np.abs(wet).max() * 0.45
out *= np.clip((DUR - t) / 0.35, 0, 1)
out = out / np.abs(out).max() * 0.89
pcm = (out * 32767).astype('<i2')
path = os.path.join(os.path.dirname(__file__), 'choir.wav')
with wave.open(path, 'wb') as w:
    w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes(pcm.tobytes())
print(path, len(pcm) / SR)
