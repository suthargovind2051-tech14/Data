// How well the bowler let go: m is where the needle stopped, 0 to 1. The green zone is 0.81 to 0.93.
export function release(at, m, rnd = Math.random) {
  const miss = Math.max(0, Math.abs(m - .87) - .06), off = k => (rnd() - .5) * 2 * Math.min(1, miss / .5) * k; // further from green, further from the target
  return { x: at.x + (miss ? off(.9) : 0), z: at.z + (miss ? off(4) : 0), pace: m > .93 ? .97 : .7 + .3 * Math.min(1, m / .81), good: !miss };
}
