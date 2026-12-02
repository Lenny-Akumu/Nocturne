#!/usr/bin/env python3
"""Builds glory.wav: "Слава Ісусу Христу!" (eSpeak NG, voice uk) doubled into a small congregation over the choir, in a church reverb.
Usage: python3 phrase.py <espeak.wav>; then embed.py."""
import os, sys, wave
import numpy as np

SR = 22050
here = os.path.dirname(__file__)

def read(p):
    w = wave.open(p)
    return np.frombuffer(w.readframes(w.getnframes()), '<i2').astype(float) / 32768, w.getframerate()

voice, sr = read(sys.argv[1])
assert sr == SR
choir, _ = read(os.path.join(here, 'choir.wav'))
rng = np.random.default_rng(3)

def shift(x, k):
    idx = np.arange(0, len(x) - 1, k)
    return np.interp(idx, np.arange(len(x)), x)

lead = 0.35
n = int(SR * 3.2)
out = np.zeros(n)
for k, d, g in [(1.0, 0.0, 1.0), (0.985, 0.021, 0.45), (1.013, 0.034, 0.4), (0.97, 0.05, 0.25)]:
    v = shift(voice, k)
    s = int((lead + d) * SR)
    out[s:s + len(v)] += v[: n - s] * g
pad = np.zeros(n)
pad[: min(n, len(choir))] = choir[:n] * 0.32
dry = out / np.abs(out).max() * 0.8 + pad
m = int(SR * 2.4)
ir = rng.standard_normal(m) * np.exp(-np.arange(m) / SR * 2.6)
ir[0] = 8.0
size = 1 << int(np.ceil(np.log2(n + m)))
wet = np.fft.irfft(np.fft.rfft(dry, size) * np.fft.rfft(ir, size), size)[:n]
mix = dry * 0.62 + wet / np.abs(wet).max() * 0.38 * np.abs(dry).max()
t = np.arange(n) / SR
mix *= np.clip((t[-1] - t) / 0.4, 0, 1)
mix = mix / np.abs(mix).max() * 0.89
path = os.path.join(here, 'glory.wav')
with wave.open(path, 'wb') as w:
    w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((mix * 32767).astype('<i2').tobytes())
print(path)
