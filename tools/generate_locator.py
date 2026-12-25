"""Non-speech locator signal. Python 3, no recordings or dependencies."""
import math
import struct
from pathlib import Path

def generate():
    rate = 16000
    out = bytearray(rate * 5 * 2)
    for start in (0.15, 0.65, 1.15, 2.65, 3.15, 3.65):
        for k in range(5200):
            t = k / rate
            envelope = min(1, t / .025, (.325 - t) / .075)
            phase = 2 * math.pi * (710 * t + 390 * t * t)
            sample = round(24700 * envelope * math.sin(phase))
            struct.pack_into('<h', out, (round(start * rate) + k) * 2, sample)
    return out

if __name__ == '__main__':
    p = Path(__file__).resolve().parents[1] / 'phone/res/raw/finder_alert.pcm'
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_bytes(generate())
