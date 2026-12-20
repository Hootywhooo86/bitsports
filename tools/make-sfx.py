#!/usr/bin/env python3
"""
Generates bitsports' original 8-bit sound effects: short square-wave and noise-channel sounds,
22.05 kHz mono 16-bit WAV, written to the Android app's res/raw. Pure standard library and
deterministic (fixed noise seed), so re-running it gives byte-identical files.

  whistle_period.wav  the referee's period-end whistle: a trilled square pair, two blasts
  buzzer_final.wav    the final buzzer: a low, gritty square chord with a noise edge
  stick_crack.wav     the slapshot crack for pull-to-refresh: a noise snap and a falling click
  puck_tink.wav       a soft puck "tink" for taps: a tiny high square blip

Run: python3 tools/make-sfx.py
"""
import os
import random
import struct
import wave

RATE = 22050
OUT = os.path.join(os.path.dirname(__file__), "..", "android", "app", "src", "main", "res", "raw")


def square(phase, duty=0.5):
    return 1.0 if (phase % 1.0) < duty else -1.0


class Noise:
    """The NES-style noise channel: a 15-bit LFSR, clocked at [rate] Hz."""

    def __init__(self, rate, short=False):
        self.reg = 1
        self.rate = rate
        self.acc = 0.0
        self.short = short

    def next(self):
        self.acc += self.rate / RATE
        while self.acc >= 1.0:
            self.acc -= 1.0
            tap = 6 if self.short else 1
            bit = (self.reg ^ (self.reg >> tap)) & 1
            self.reg = (self.reg >> 1) | (bit << 14)
        return 1.0 if self.reg & 1 else -1.0


def env(t, length, attack=0.004, release=0.03):
    a = min(1.0, t / attack) if attack > 0 else 1.0
    r = min(1.0, (length - t) / release) if release > 0 else 1.0
    return max(0.0, min(a, r))


def whistle():
    out = []
    # Two blasts, the second longer: "fweet — fweeeet". The pea in the whistle is a 28 Hz trill
    # between two close pitches, stepped like a chip would.
    for length, gap in ((0.16, 0.07), (0.42, 0.0)):
        p1 = p2 = 0.0
        n = int(length * RATE)
        for i in range(n):
            t = i / RATE
            trill = 1.0 if int(t * 28) % 2 == 0 else 1.045
            p1 += 2093.0 * trill / RATE  # C7
            p2 += 2637.0 * trill / RATE  # E7
            v = square(p1, 0.25) * 0.20 + square(p2, 0.25) * 0.12
            out.append(v * env(t, length, 0.008, 0.05))
        out.extend([0.0] * int(gap * RATE))
    return out


def buzzer():
    out = []
    length = 1.25
    n = int(length * RATE)
    notes = (98.0, 103.8, 146.8)  # G2, a sour G#2, D3: the arena buzzer's grind
    phases = [0.0, 0.0, 0.0]
    noise = Noise(5500)
    for i in range(n):
        t = i / RATE
        v = 0.0
        for k, f in enumerate(notes):
            phases[k] += f / RATE
            v += square(phases[k], 0.5 if k != 1 else 0.375) * (0.20, 0.14, 0.12)[k]
        v += noise.next() * 0.05
        out.append(v * env(t, length, 0.01, 0.12))
    return out


def crack():
    out = []
    length = 0.22
    n = int(length * RATE)
    snap = Noise(16000)
    click = 0.0
    for i in range(n):
        t = i / RATE
        # A hard noise transient that dies in ~40 ms ...
        v = snap.next() * 0.55 * max(0.0, 1.0 - t / 0.045) ** 2
        # ... over a square click falling from 1.4 kHz, like the stick flexing back.
        f = 1400.0 * (1.0 - min(1.0, t / 0.12)) + 180.0
        click += f / RATE
        v += square(click) * 0.22 * max(0.0, 1.0 - t / 0.12)
        # The puck leaving: a short, quieter noise tail.
        if t > 0.06:
            v += snap.next() * 0.08 * max(0.0, 1.0 - (t - 0.06) / 0.16)
        out.append(v * env(t, length, 0.0005, 0.02))
    return out


def tink():
    out = []
    length = 0.07
    n = int(length * RATE)
    p = 0.0
    for i in range(n):
        t = i / RATE
        f = 3136.0 if t < 0.012 else 2349.0  # G7 then D7: a two-step chip "tink"
        p += f / RATE
        out.append(square(p, 0.125) * 0.16 * max(0.0, 1.0 - t / length) ** 1.5 * env(t, length, 0.001, 0.005))
    return out


def write(name, samples):
    os.makedirs(OUT, exist_ok=True)
    path = os.path.normpath(os.path.join(OUT, name))
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(b"".join(struct.pack("<h", int(max(-1.0, min(1.0, s)) * 32000)) for s in samples))
    print(f"wrote {path} ({len(samples) / RATE:.2f}s)")


if __name__ == "__main__":
    random.seed(128)
    write("whistle_period.wav", whistle())
    write("buzzer_final.wav", buzzer())
    write("stick_crack.wav", crack())
    write("puck_tink.wav", tink())
