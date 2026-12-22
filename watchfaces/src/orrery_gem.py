"""Round brilliant used by the gem-set bezels."""
from kit import *
def brilliant(at, r, z, m, spin=0, n=8, depth=.55):
    vs = []; T = r * .55
    for i in range(n): a = math.tau * i / n; vs.append((T * math.cos(a), T * math.sin(a), r * depth))
    for i in range(n): a = math.tau * (i + .5) / n; vs.append((r * .80 * math.cos(a), r * .80 * math.sin(a), r * depth * .62))
    for i in range(2 * n): a = math.tau * i / (2 * n); vs.append((r * math.cos(a), r * math.sin(a), 0))
    fs = [tuple(range(n))]
    for i in range(n):
        j = (i + 1) % n; g0 = 2 * n + 2 * i; g1 = 2 * n + (2 * i + 1) % (2 * n); g2 = 2 * n + (2 * i + 2) % (2 * n)
        fs += [(i, n + i, j), (n + i, g1, g2), (n + i, g0, g1), (i, g0, n + i), (j, n + i, g2)]
    return mesh(vs, fs, m, at=(*at, z), rot=spin)
