#!/usr/bin/env python3
"""Sintetiza los efectos de sonido de la app (WAV 44.1 kHz mono) en res/raw/.

Sin dependencias: solo la biblioteca estándar. Ejecutar: python3 tools/gen_sounds.py
"""
import math
import os
import random
import struct
import wave

SR = 44100
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "res", "raw")
TAU = 2 * math.pi


def n(sec):
    return int(sec * SR)


def save(name, x, peak=0.9):
    m = max(abs(v) for v in x) or 1.0
    g = peak / m
    # fundido final de 3 ms para evitar clics
    fade = min(len(x), n(0.003))
    for i in range(fade):
        x[len(x) - 1 - i] *= i / fade
    os.makedirs(OUT, exist_ok=True)
    with wave.open(os.path.join(OUT, name + ".wav"), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(b"".join(struct.pack("<h", int(max(-1.0, min(1.0, v * g)) * 32767)) for v in x))


def impact(dur, freqs, rates, amps, noise_amp, noise_rate, seed):
    """Golpe percusivo: modos resonantes que decaen rápido + ráfaga de ruido."""
    rnd = random.Random(seed)
    N = n(dur)
    out = [0.0] * N
    for f, r, a in zip(freqs, rates, amps):
        ph = rnd.random() * TAU
        for i in range(N):
            t = i / SR
            out[i] += a * math.exp(-t * r) * math.sin(TAU * f * t + ph)
    prev = 0.0
    for i in range(N):
        t = i / SR
        w = rnd.uniform(-1, 1)
        out[i] += noise_amp * math.exp(-t * noise_rate) * (w - prev)
        prev = w
    for i in range(min(N, 12)):
        out[i] *= i / 12
    return out


def reverb(x, taps=((1601, 0.28), (2311, 0.22), (3203, 0.17), (4409, 0.12))):
    for i in range(len(x)):
        for dly, g in taps:
            if i >= dly:
                x[i] += g * x[i - dly]
    return x


def bell(out, freq, start, amp=1.0):
    partials = ((1.0, 1.0, 2.4), (2.0, 0.42, 3.6), (2.76, 0.28, 5.0), (4.07, 0.14, 7.5), (5.4, 0.07, 10.0))
    s = n(start)
    for ratio, a, dec in partials:
        f = freq * ratio
        for i in range(s, len(out)):
            t = (i - s) / SR
            env = min(1.0, t / 0.004) * math.exp(-t * dec)
            if env < 1e-4 and t > 0.01:
                break
            out[i] += amp * a * env * math.sin(TAU * f * t)


def main():
    # Dado contra el borde de madera (3 variantes)
    base = (1650, 2900, 4300, 6100)
    for k, mul in enumerate((1.0, 0.9, 1.12), start=1):
        save("wood%d" % k, impact(0.11, [f * mul for f in base], (150, 210, 290, 400),
                                  (1.0, 0.6, 0.35, 0.2), 0.7, 650, k))

    # Dado contra dado (resina, más brillante)
    for k, mul in enumerate((1.0, 1.15), start=1):
        save("clack%d" % k, impact(0.08, [f * mul for f in (3300, 5200, 7400, 9800)],
                                   (240, 300, 400, 500), (1.0, 0.7, 0.45, 0.25), 0.9, 1100, 10 + k))

    # Caída sobre el tapete (golpe sordo)
    rnd = random.Random(7)
    N = n(0.2)
    x = [0.0] * N
    lp = 0.0
    for i in range(N):
        t = i / SR
        x[i] += math.exp(-t * 42) * math.sin(TAU * 150 * t)
        x[i] += 0.6 * math.exp(-t * 30) * math.sin(TAU * 92 * t)
        lp += (rnd.uniform(-1, 1) - lp) * 0.08
        x[i] += 3.0 * math.exp(-t * 55) * lp
        x[i] += 0.22 * math.exp(-t * 380) * math.sin(TAU * 2400 * t)
    for i in range(12):
        x[i] *= i / 12
    save("land", x, 0.85)

    # Whoosh del lanzamiento
    rnd = random.Random(3)
    T = 0.45
    N = n(T)
    x = [0.0] * N
    lp1 = lp2 = 0.0
    for i in range(N):
        t = i / SR
        p = t / T
        a = 0.02 + 0.22 * math.sin(math.pi * p) ** 2
        w = rnd.uniform(-1, 1)
        lp1 += (w - lp1) * a
        lp2 += (lp1 - lp2) * 0.02
        x[i] = (lp1 - lp2) * math.sin(math.pi * p) ** 1.5
    save("whoosh", x, 0.6)

    # Campanita de resultado
    x = [0.0] * n(1.5)
    bell(x, 1318.5, 0.0, 1.0)
    bell(x, 1975.5, 0.085, 0.8)
    save("chime", reverb(x), 0.75)

    # Jackpot (dobles/triples): arpegio + destellos
    x = [0.0] * n(2.0)
    for f, st in ((1046.5, 0.0), (1318.5, 0.07), (1568.0, 0.14), (2093.0, 0.21), (2637.0, 0.30)):
        bell(x, f, st, 0.9)
    rnd = random.Random(99)
    for _ in range(45):
        f = rnd.uniform(3000, 7000)
        s = n(rnd.uniform(0.3, 1.3))
        for i in range(s, min(len(x), s + n(0.25))):
            t = (i - s) / SR
            x[i] += 0.07 * math.exp(-t * 28) * math.sin(TAU * f * t)
    save("jackpot", reverb(x), 0.8)

    # Tick de interfaz
    save("tick", impact(0.04, (2600, 5200), (500, 700), (1.0, 0.3), 0.3, 2000, 42), 0.5)


if __name__ == "__main__":
    main()
