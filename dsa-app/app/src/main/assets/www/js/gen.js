/* Frame generators: one per algorithm. Each returns { type, frames, spec? }.
   `fields` says which inputs the lesson lets the learner edit:
   a = number list, t = number (its label in tl), s/s2 = text. */
const G = {};
const clone = x => JSON.parse(JSON.stringify(x));
const INF = '∞';

/* ---------- helpers for array scenes ---------- */
function arrRec(a) {
  const ids = a.map((_, i) => 'b' + i), frames = [];
  return {
    a, ids, frames,
    snap(o) { frames.push({ a: [...a], ids: [...ids], cls: o.cls || {}, ptrs: o.ptrs || {}, msg: o.msg, line: o.line, vars: o.vars, rows: o.rows }); },
    swap(i, j) { [a[i], a[j]] = [a[j], a[i]]; [ids[i], ids[j]] = [ids[j], ids[i]]; },
    move(from, to) { // remove at `from`, insert at `to` (to <= from)
      const v = a.splice(from, 1)[0], id = ids.splice(from, 1)[0]; a.splice(to, 0, v); ids.splice(to, 0, id);
    },
  };
}
const range = (lo, hi, c) => { const o = {}; for (let k = lo; k <= hi; k++) o[k] = c; return o; };
const merge = (...os) => Object.assign({}, ...os);

/* ---------- searching ---------- */
G.linear = {
  fields: ['a', 't'], tl: 'target', input: { a: [7, 3, 9, 4, 1, 8, 5], t: 8 },
  pseudo: ['for i = 0 to n-1:', '  if a[i] == target:', '    return i', 'return -1'],
  run({ a, t }) {
    const R = arrRec([...a]);
    R.snap({ msg: `Look for <b>${t}</b> by checking each box from left to right.` });
    for (let i = 0; i < a.length; i++) {
      R.snap({ cls: merge(range(0, i - 1, 'dim'), { [i]: 'cmp' }), ptrs: { i }, line: 1, vars: { i, 'a[i]': a[i], target: t }, msg: `Is a[${i}] = ${a[i]} equal to ${t}?` });
      if (a[i] === t) { R.snap({ cls: merge(range(0, i - 1, 'dim'), { [i]: 'found' }), ptrs: { i }, line: 2, vars: { i }, msg: `🎉 Found ${t} at index ${i} after ${i + 1} checks.` }); return { type: 'bars', frames: R.frames }; }
    }
    R.snap({ cls: range(0, a.length - 1, 'dim'), line: 3, msg: `${t} is not in the list: we checked all ${a.length} items. That's the O(n) worst case.` });
    return { type: 'bars', frames: R.frames };
  },
};

G.binary = {
  fields: ['a', 't'], tl: 'target', input: { a: [2, 5, 8, 12, 16, 23, 38, 56, 72, 91], t: 23 },
  pseudo: ['lo = 0, hi = n-1', 'while lo <= hi:', '  mid = (lo + hi) / 2', '  if a[mid] == target: return mid', '  if a[mid] < target: lo = mid + 1', '  else: hi = mid - 1', 'return -1'],
  run({ a, t }) {
    a = [...a].sort((x, y) => x - y);
    const R = arrRec(a); let lo = 0, hi = a.length - 1, steps = 0;
    const out = () => merge(range(0, lo - 1, 'dim'), range(hi + 1, a.length - 1, 'dim'));
    R.snap({ ptrs: { lo, hi }, line: 0, vars: { lo, hi }, msg: `Binary search needs a <b>sorted</b> list. Search space: everything.` });
    while (lo <= hi) {
      const mid = (lo + hi) >> 1; steps++;
      R.snap({ cls: merge(out(), { [mid]: 'cmp' }), ptrs: { lo, mid, hi }, line: 2, vars: { lo, mid, hi }, msg: `Middle index is ${mid}, value ${a[mid]}.` });
      if (a[mid] === t) { R.snap({ cls: merge(out(), { [mid]: 'found' }), ptrs: { mid }, line: 3, vars: { mid }, msg: `🎉 Found ${t} in only ${steps} steps (linear search could need ${a.length}).` }); return { type: 'bars', frames: R.frames }; }
      if (a[mid] < t) { lo = mid + 1; R.snap({ cls: out(), ptrs: { lo, hi }, line: 4, vars: { lo, hi }, msg: `${a[mid]} < ${t}, so the answer can only be on the right. Throw away the left half.` }); }
      else { hi = mid - 1; R.snap({ cls: out(), ptrs: { lo, hi }, line: 5, vars: { lo, hi }, msg: `${a[mid]} > ${t}, so the answer can only be on the left. Throw away the right half.` }); }
    }
    R.snap({ cls: range(0, a.length - 1, 'dim'), line: 6, msg: `lo passed hi: ${t} is not in the list (${steps} steps).` });
    return { type: 'bars', frames: R.frames };
  },
};

/* ---------- sorting ---------- */
G.bubble = {
  fields: ['a'], input: { a: [5, 1, 4, 2, 8, 3] },
  pseudo: ['for i = 0 to n-2:', '  for j = 0 to n-2-i:', '    if a[j] > a[j+1]:', '      swap(a[j], a[j+1])', '  // largest left is now at the end'],
  run({ a }) {
    const R = arrRec([...a]), n = a.length; let swaps = 0;
    R.snap({ msg: 'Bubble sort: compare neighbours and swap if they are in the wrong order. Big values "bubble" to the right.' });
    for (let i = 0; i < n - 1; i++) {
      let swapped = false;
      for (let j = 0; j < n - 1 - i; j++) {
        const done = range(n - i, n - 1, 'done');
        R.snap({ cls: merge(done, { [j]: 'cmp', [j + 1]: 'cmp' }), ptrs: { j, 'j+1': j + 1 }, line: 2, vars: { i, j, swaps }, msg: `Compare ${R.a[j]} and ${R.a[j + 1]}.` });
        if (R.a[j] > R.a[j + 1]) {
          R.swap(j, j + 1); swaps++; swapped = true;
          R.snap({ cls: merge(done, { [j]: 'swap', [j + 1]: 'swap' }), ptrs: { j, 'j+1': j + 1 }, line: 3, vars: { i, j, swaps }, msg: `${R.a[j + 1]} > ${R.a[j]}, swap them!` });
        }
      }
      R.snap({ cls: range(n - 1 - i, n - 1, 'done'), line: 4, vars: { i, swaps }, msg: `Pass ${i + 1} done: ${R.a[n - 1 - i]} is locked in its final place.` });
      if (!swapped) { R.snap({ cls: range(0, n - 1, 'done'), line: 4, msg: `No swaps in this pass, so the list is already sorted. Stop early! (${swaps} swaps total)` }); return { type: 'bars', frames: R.frames }; }
    }
    R.snap({ cls: range(0, n - 1, 'done'), msg: `✅ Sorted with ${swaps} swaps.` });
    return { type: 'bars', frames: R.frames };
  },
};

G.selection = {
  fields: ['a'], input: { a: [29, 10, 14, 37, 13, 5] },
  pseudo: ['for i = 0 to n-2:', '  min = i', '  for j = i+1 to n-1:', '    if a[j] < a[min]: min = j', '  swap(a[i], a[min])'],
  run({ a }) {
    const R = arrRec([...a]), n = a.length;
    R.snap({ msg: 'Selection sort: find the smallest item in the unsorted part, put it at the front. Repeat.' });
    for (let i = 0; i < n - 1; i++) {
      let m = i; const done = range(0, i - 1, 'done');
      R.snap({ cls: merge(done, { [i]: 'pivot' }), ptrs: { i, min: m }, line: 1, vars: { i, min: m }, msg: `Assume a[${i}] = ${R.a[i]} is the smallest for now.` });
      for (let j = i + 1; j < n; j++) {
        R.snap({ cls: merge(done, { [m]: 'pivot', [j]: 'cmp' }), ptrs: { i, j, min: m }, line: 3, vars: { i, j, min: m }, msg: `Is ${R.a[j]} smaller than ${R.a[m]}?` });
        if (R.a[j] < R.a[m]) { m = j; R.snap({ cls: merge(done, { [m]: 'pivot' }), ptrs: { i, min: m }, line: 3, vars: { i, j, min: m }, msg: `Yes! New smallest: ${R.a[m]}.` }); }
      }
      if (m !== i) { R.swap(i, m); R.snap({ cls: merge(done, { [i]: 'swap', [m]: 'swap' }), ptrs: { i, min: m }, line: 4, vars: { i, min: m }, msg: `Swap the smallest (${R.a[i]}) into position ${i}.` }); }
      R.snap({ cls: range(0, i, 'done'), line: 4, msg: `Positions 0..${i} are sorted.` });
    }
    R.snap({ cls: range(0, n - 1, 'done'), msg: '✅ Sorted! Selection sort always does about n²/2 comparisons, but at most n-1 swaps.' });
    return { type: 'bars', frames: R.frames };
  },
};

G.insertion = {
  fields: ['a'], input: { a: [12, 11, 13, 5, 6, 2] },
  pseudo: ['for i = 1 to n-1:', '  key = a[i]; j = i - 1', '  while j >= 0 and a[j] > key:', '    a[j+1] = a[j]; j--   // shift right', '  a[j+1] = key'],
  run({ a }) {
    const R = arrRec([...a]), n = a.length;
    R.snap({ cls: { 0: 'done' }, msg: 'Insertion sort works like sorting cards in your hand: take the next card and slide it left into place.' });
    for (let i = 1; i < n; i++) {
      const key = R.a[i]; let j = i;
      R.snap({ cls: merge(range(0, i - 1, 'done'), { [i]: 'pivot' }), ptrs: { i }, line: 1, vars: { i, key }, msg: `Pick key = ${key}.` });
      while (j > 0 && R.a[j - 1] > key) {
        R.snap({ cls: merge(range(0, i, 'done'), { [j - 1]: 'cmp', [j]: 'pivot' }), ptrs: { j: j - 1 }, line: 2, vars: { i, j: j - 1, key }, msg: `${R.a[j - 1]} > ${key}, so shift ${R.a[j - 1]} to the right.` });
        R.swap(j - 1, j); j--;
        R.snap({ cls: merge(range(0, i, 'done'), { [j]: 'pivot', [j + 1]: 'swap' }), line: 3, vars: { i, j, key }, msg: `Shifted.` });
      }
      R.snap({ cls: merge(range(0, i, 'done'), { [j]: 'found' }), line: 4, vars: { i, key }, msg: `${key} is in place at index ${j}. The first ${i + 1} items are sorted.` });
    }
    R.snap({ cls: range(0, n - 1, 'done'), msg: '✅ Sorted! Insertion sort is very fast when the list is already almost sorted.' });
    return { type: 'bars', frames: R.frames };
  },
};

G.merge = {
  fields: ['a'], input: { a: [38, 27, 43, 3, 9, 82, 10] },
  pseudo: ['mergeSort(lo, hi):', '  if lo >= hi: return', '  mid = (lo + hi) / 2', '  mergeSort(lo, mid); mergeSort(mid+1, hi)', '  merge: compare fronts of both halves', '    take the smaller one first', '  // a[lo..hi] is now sorted'],
  run({ a }) {
    const R = arrRec([...a]), n = a.length;
    R.snap({ msg: 'Merge sort: split the list in halves until each piece has 1 item, then merge sorted pieces back together.' });
    const ms = (lo, hi, depth) => {
      if (lo >= hi) return;
      const mid = (lo + hi) >> 1;
      R.snap({ cls: merge(range(0, n - 1, 'dim'), range(lo, mid, 'win'), range(mid + 1, hi, 'pivot')), ptrs: { lo, hi }, line: 2, vars: { lo, mid, hi, depth }, msg: `Split [${lo}..${hi}] into [${lo}..${mid}] and [${mid + 1}..${hi}].` });
      ms(lo, mid, depth + 1); ms(mid + 1, hi, depth + 1);
      let i = lo, m = mid, j = mid + 1;
      while (i <= m && j <= hi) {
        R.snap({ cls: merge(range(0, n - 1, 'dim'), range(lo, i - 1, 'done'), range(i, m, 'win'), range(j, hi, 'pivot'), { [i]: 'cmp', [j]: 'cmp' }), ptrs: { L: i, R: j }, line: 4, vars: { lo, hi }, msg: `Merge: compare ${R.a[i]} (left) and ${R.a[j]} (right).` });
        if (R.a[i] <= R.a[j]) { i++; }
        else { R.move(j, i); i++; m++; j++; R.snap({ cls: merge(range(0, n - 1, 'dim'), range(lo, i - 2, 'done'), { [i - 1]: 'swap' }), line: 5, msg: `${R.a[i - 1]} is smaller, it moves in front.` }); }
      }
      R.snap({ cls: merge(range(0, n - 1, 'dim'), range(lo, hi, 'done')), ptrs: { lo, hi }, line: 6, msg: `[${lo}..${hi}] merged: ${R.a.slice(lo, hi + 1).join(', ')}` });
    };
    ms(0, n - 1, 0);
    R.snap({ cls: range(0, n - 1, 'done'), msg: '✅ Sorted! Always O(n log n), even in the worst case.' });
    return { type: 'bars', frames: R.frames };
  },
};

G.quick = {
  fields: ['a'], input: { a: [10, 80, 30, 90, 40, 50, 70] },
  pseudo: ['quickSort(lo, hi):', '  if lo >= hi: return', '  pivot = a[hi]; i = lo', '  for j = lo to hi-1:', '    if a[j] < pivot: swap(a[i], a[j]); i++', '  swap(a[i], a[hi])   // pivot lands in place', '  quickSort(lo, i-1); quickSort(i+1, hi)'],
  run({ a }) {
    const R = arrRec([...a]), n = a.length, fixed = {};
    R.snap({ msg: 'Quick sort: choose a pivot, move smaller items to its left and bigger to its right, then sort each side.' });
    const qs = (lo, hi) => {
      if (lo > hi) return;
      if (lo === hi) { fixed[lo] = 'done'; return; }
      const p = R.a[hi]; let i = lo;
      const base = () => merge(range(0, n - 1, 'dim'), range(lo, hi, ''), fixed);
      R.snap({ cls: merge(base(), { [hi]: 'pivot' }), ptrs: { lo, hi }, line: 2, vars: { lo, hi, pivot: p }, msg: `Pivot = ${p} (last item of [${lo}..${hi}]).` });
      for (let j = lo; j < hi; j++) {
        R.snap({ cls: merge(base(), range(lo, i - 1, 'win'), { [j]: 'cmp', [hi]: 'pivot' }), ptrs: { i, j }, line: 4, vars: { i, j, pivot: p }, msg: `Is ${R.a[j]} < ${p}?` });
        if (R.a[j] < p) {
          R.swap(i, j); i++;
          R.snap({ cls: merge(base(), range(lo, i - 1, 'win'), { [i - 1]: 'swap', [hi]: 'pivot' }), ptrs: { i, j }, line: 4, vars: { i, j, pivot: p }, msg: `Yes, move it to the "smaller" side.` });
        }
      }
      R.swap(i, hi); fixed[i] = 'done';
      R.snap({ cls: merge(base(), { [i]: 'found' }), ptrs: { i }, line: 5, vars: { pivot: p, i }, msg: `Pivot ${p} is now in its final position ${i}.` });
      qs(lo, i - 1); qs(i + 1, hi);
    };
    qs(0, n - 1);
    R.snap({ cls: range(0, n - 1, 'done'), line: 6, msg: '✅ Sorted! Average O(n log n); worst case O(n²) if pivots are always the smallest or largest.' });
    return { type: 'bars', frames: R.frames };
  },
};

G.heap = {
  fields: ['a'], input: { a: [4, 10, 3, 5, 1, 8, 7] },
  pseudo: ['build max-heap (heapify from n/2-1 down to 0)', 'for end = n-1 down to 1:', '  swap(a[0], a[end])   // max goes to the end', '  heapify(0, end)', 'heapify(i, size): largest of i, 2i+1, 2i+2', '  if largest != i: swap, continue down'],
  run({ a }) {
    const R = arrRec([...a]), n = a.length; let fixedFrom = n;
    const heapify = (i, size) => {
      for (;;) {
        const l = 2 * i + 1, r = 2 * i + 2; let big = i;
        const kids = {}; if (l < size) kids[l] = 'cmp'; if (r < size) kids[r] = 'cmp';
        if (l >= size) return;
        R.snap({ cls: merge(range(fixedFrom, n - 1, 'done'), kids, { [i]: 'pivot' }), ptrs: { i, L: l < size ? l : -1, R: r < size ? r : -1 }, line: 4, vars: { i, size }, msg: `Parent ${R.a[i]} vs children ${l < size ? R.a[l] : '-'}${r < size ? ', ' + R.a[r] : ''}.` });
        if (R.a[l] > R.a[big]) big = l;
        if (r < size && R.a[r] > R.a[big]) big = r;
        if (big === i) return;
        R.swap(i, big);
        R.snap({ cls: merge(range(fixedFrom, n - 1, 'done'), { [i]: 'swap', [big]: 'swap' }), line: 5, vars: { i, big }, msg: `A child is bigger, swap it up.` });
        i = big;
      }
    };
    R.snap({ msg: 'Heap sort: think of the array as a tree (children of i are 2i+1 and 2i+2). First build a max-heap: every parent ≥ its children.' });
    for (let i = (n >> 1) - 1; i >= 0; i--) heapify(i, n);
    R.snap({ cls: { 0: 'found' }, line: 0, msg: `Max-heap built. The biggest value ${R.a[0]} is at the root (index 0).` });
    for (let end = n - 1; end > 0; end--) {
      R.swap(0, end); fixedFrom = end;
      R.snap({ cls: merge(range(end, n - 1, 'done'), { [0]: 'swap' }), line: 2, vars: { end }, msg: `Move the max ${R.a[end]} to the end. It's now fixed.` });
      heapify(0, end);
    }
    R.snap({ cls: range(0, n - 1, 'done'), msg: '✅ Sorted in O(n log n) using no extra memory.' });
    return { type: 'bars', frames: R.frames };
  },
};

G.counting = {
  fields: ['a'], input: { a: [4, 2, 2, 8, 3, 3, 1, 7, 2] },
  pseudo: ['count = array of zeros, size max+1', 'for v in a: count[v]++', 'for v = 0 to max:', '  write v count[v] times'],
  run({ a }) {
    a = a.map(v => Math.max(0, Math.min(9, Math.round(v))));
    const R = arrRec([...a]), max = Math.max(...a), count = Array(max + 1).fill(0), out = [];
    const rows = hl => [{ label: 'count', vals: [...count], hl: hl || {}, idx: true }, { label: 'output', vals: [...out] }];
    R.snap({ rows: rows(), line: 0, msg: `Counting sort works for small whole numbers (here 0..${max}). Make a counter box for every possible value.` });
    a.forEach((v, i) => {
      count[v]++;
      R.snap({ cls: merge(range(0, i - 1, 'dim'), { [i]: 'cmp' }), ptrs: { i }, rows: rows({ [v]: 'hl' }), line: 1, vars: { v, [`count[${v}]`]: count[v] }, msg: `Saw ${v}: count[${v}] becomes ${count[v]}.` });
    });
    for (let v = 0; v <= max; v++) {
      for (let k = 0; k < count[v]; k++) { out.push(v); R.snap({ cls: range(0, a.length - 1, 'dim'), rows: rows({ [v]: 'ok' }), line: 3, vars: { v }, msg: `Write ${v} (${k + 1} of ${count[v]}).` }); }
    }
    const R2 = arrRec(out); R2.snap({ cls: range(0, out.length - 1, 'done'), rows: rows(), msg: `✅ Sorted with zero comparisons: O(n + k) where k is the value range.` });
    return { type: 'bars', frames: [...R.frames, ...R2.frames] };
  },
};

/* ---------- array techniques ---------- */
G.twoptr = {
  fields: ['a', 't'], tl: 'target sum', input: { a: [1, 3, 4, 6, 8, 11, 15], t: 14 },
  pseudo: ['l = 0, r = n-1', 'while l < r:', '  s = a[l] + a[r]', '  if s == target: return (l, r)', '  if s < target: l++', '  else: r--'],
  run({ a, t }) {
    a = [...a].sort((x, y) => x - y);
    const R = arrRec(a); let l = 0, r = a.length - 1;
    R.snap({ ptrs: { l, r }, line: 0, msg: `Find two numbers that add up to ${t}. Start one pointer at each end of the sorted list.` });
    while (l < r) {
      const s = a[l] + a[r];
      R.snap({ cls: { [l]: 'cmp', [r]: 'cmp' }, ptrs: { l, r }, line: 2, vars: { l, r, sum: s }, msg: `${a[l]} + ${a[r]} = ${s}` });
      if (s === t) { R.snap({ cls: { [l]: 'found', [r]: 'found' }, ptrs: { l, r }, line: 3, msg: `🎉 Pair found: ${a[l]} + ${a[r]} = ${t}. Only O(n) steps, no nested loops!` }); return { type: 'bars', frames: R.frames }; }
      if (s < t) { l++; R.snap({ cls: range(0, l - 1, 'dim'), ptrs: { l, r }, line: 4, msg: `Too small, so move the left pointer right (to a bigger number).` }); }
      else { r--; R.snap({ cls: range(r + 1, a.length - 1, 'dim'), ptrs: { l, r }, line: 5, msg: `Too big, so move the right pointer left (to a smaller number).` }); }
    }
    R.snap({ cls: range(0, a.length - 1, 'dim'), msg: `Pointers met: no pair adds up to ${t}.` });
    return { type: 'bars', frames: R.frames };
  },
};

G.window = {
  fields: ['a', 't'], tl: 'window size k', input: { a: [2, 1, 5, 1, 3, 2, 6, 1], t: 3 },
  pseudo: ['sum = a[0] + ... + a[k-1]; best = sum', 'for r = k to n-1:', '  sum += a[r] - a[r-k]   // slide by one', '  best = max(best, sum)'],
  run({ a, t }) {
    const k = Math.max(1, Math.min(a.length, Math.round(t))), R = arrRec([...a]);
    let sum = a.slice(0, k).reduce((x, y) => x + y, 0), best = sum, bestL = 0;
    R.snap({ cls: range(0, k - 1, 'win'), ptrs: { L: 0, R: k - 1 }, line: 0, vars: { sum, best }, msg: `Biggest sum of ${k} items in a row? First window sum = ${sum}.` });
    for (let r = k; r < a.length; r++) {
      const L = r - k + 1;
      R.snap({ cls: merge(range(L - 1, r - 1, 'win'), { [L - 1]: 'swap', [r]: 'cmp' }), ptrs: { L: L - 1, R: r }, line: 2, vars: { sum, best }, msg: `Slide: add ${a[r]}, remove ${a[r - k]}.` });
      sum += a[r] - a[r - k];
      if (sum > best) { best = sum; bestL = L; }
      R.snap({ cls: range(L, r, 'win'), ptrs: { L, R: r }, line: 3, vars: { sum, best }, msg: `Window sum = ${sum}. Best so far = ${best}.` });
    }
    R.snap({ cls: range(bestL, bestL + k - 1, 'found'), ptrs: { L: bestL }, vars: { best }, msg: `✅ Best window: [${a.slice(bestL, bestL + k).join(', ')}] = ${best}. Each step reuses the last sum, so it's O(n), not O(n·k).` });
    return { type: 'bars', frames: R.frames };
  },
};

G.prefix = {
  fields: ['a'], input: { a: [3, 1, 4, 1, 5, 9, 2] },
  pseudo: ['pre[0] = 0', 'for i = 0 to n-1: pre[i+1] = pre[i] + a[i]', 'sum(l..r) = pre[r+1] - pre[l]'],
  run({ a }) {
    const R = arrRec([...a]), pre = [0];
    const rows = hl => [{ label: 'pre', vals: [...pre], hl: hl || {}, idx: true }];
    R.snap({ rows: rows(), line: 0, msg: 'Prefix sums: pre[i] = total of the first i items. Build once, then any range sum is one subtraction.' });
    a.forEach((v, i) => {
      pre.push(pre[i] + v);
      R.snap({ cls: merge(range(0, i - 1, 'done'), { [i]: 'cmp' }), rows: rows({ [i + 1]: 'hl', [i]: 'ok' }), line: 1, vars: { i, [`pre[${i + 1}]`]: pre[i + 1] }, msg: `pre[${i + 1}] = pre[${i}] + a[${i}] = ${pre[i]} + ${v} = ${pre[i + 1]}` });
    });
    const l = 1, r = Math.min(a.length - 1, 4);
    R.snap({ cls: range(l, r, 'found'), ptrs: { l, r }, rows: rows({ [r + 1]: 'hl', [l]: 'bad' }), line: 2, vars: { l, r }, msg: `Query: sum of a[${l}..${r}] = pre[${r + 1}] - pre[${l}] = ${pre[r + 1]} - ${pre[l]} = <b>${pre[r + 1] - pre[l]}</b>. O(1) per question!` });
    return { type: 'bars', frames: R.frames };
  },
};

G.kadane = {
  fields: ['a'], input: { a: [-2, 1, -3, 4, -1, 2, 1, -5, 4] },
  pseudo: ['cur = 0, best = -∞', 'for x in a:', '  cur = max(x, cur + x)   // extend or restart', '  best = max(best, cur)'],
  run({ a }) {
    const R = arrRec([...a]); let cur = 0, best = -Infinity, s = 0, bs = 0, be = 0;
    R.snap({ line: 0, msg: 'Kadane: find the subarray with the largest sum. At each item: is it better to continue the current run, or start fresh here?' });
    a.forEach((x, i) => {
      if (cur + x < x) { cur = x; s = i; R.snap({ cls: { [i]: 'pivot' }, ptrs: { i }, line: 2, vars: { cur, best: best === -Infinity ? '-∞' : best }, msg: `Old run was dragging us down. Restart at ${x}.` }); }
      else { cur += x; R.snap({ cls: merge(range(s, i - 1, 'win'), { [i]: 'cmp' }), ptrs: { i }, line: 2, vars: { cur, best: best === -Infinity ? '-∞' : best }, msg: `Extend the run with ${x}: cur = ${cur}.` }); }
      if (cur > best) { best = cur; bs = s; be = i; R.snap({ cls: range(bs, be, 'found'), ptrs: { i }, line: 3, vars: { cur, best }, msg: `New best sum: ${best}!` }); }
    });
    R.snap({ cls: range(bs, be, 'found'), vars: { best }, msg: `✅ Max subarray [${a.slice(bs, be + 1).join(', ')}] has sum ${best}. One pass: O(n).` });
    return { type: 'bars', frames: R.frames };
  },
};

/* ---------- linear data structures ---------- */
G.stack = {
  fields: ['s'], sl: 'brackets', input: { s: '{[()()]}' },
  pseudo: ['for ch in s:', '  if ch is an opening bracket: push(ch)', '  else if stack empty or top does not match: return false', '  else: pop()', 'return stack is empty'],
  run({ s }) {
    const chars = [...s].filter(c => '()[]{}'.includes(c)), st = [], frames = [], pair = { ')': '(', ']': '[', '}': '{' };
    let uid = 0;
    const snap = (i, msg, line, c) => frames.push({ groups: [
      { title: 'Input', items: chars.map((ch, k) => ({ id: 'in' + k, v: ch, c: k === i ? (c || 'hl') : k < i ? 'ok' : '' })) },
      { title: 'Stack (top is up)', col: true, items: st.map(x => ({ id: x.id, v: x.v })) },
    ], msg, line });
    snap(-1, 'Check if brackets are balanced. A stack is Last-In-First-Out: the last opening bracket must close first.', null);
    for (let i = 0; i < chars.length; i++) {
      const ch = chars[i];
      if ('([{'.includes(ch)) { st.push({ id: 's' + uid++, v: ch }); snap(i, `"${ch}" opens: push it on the stack.`, 1); }
      else if (!st.length || st[st.length - 1].v !== pair[ch]) { snap(i, `❌ "${ch}" has no matching "${pair[ch]}" on top. Not balanced.`, 2, 'bad'); return { type: 'boxes', frames }; }
      else { st.pop(); snap(i, `"${ch}" matches the top "${pair[ch]}": pop it.`, 3); }
    }
    snap(chars.length, st.length ? `❌ ${st.length} bracket(s) never closed. Not balanced.` : '✅ Stack is empty at the end: balanced!', 4);
    return { type: 'boxes', frames };
  },
};

G.queue = {
  fields: [], input: {},
  pseudo: ['enqueue(x): add x at the rear', 'dequeue(): remove from the front', 'peek(): look at the front'],
  run() {
    const ops = [['enq', 'Asha'], ['enq', 'Ben'], ['enq', 'Chen'], ['deq'], ['enq', 'Dev'], ['peek'], ['deq'], ['enq', 'Eve'], ['deq']];
    const q = [], frames = [], served = []; let uid = 0;
    const snap = (msg, line, hlFront) => frames.push({ groups: [
      { title: 'Queue (front → rear)', arrows: true, items: q.map((x, k) => ({ id: x.id, v: x.v, c: k === 0 && hlFront ? hlFront : '', tag: k === 0 ? 'front' : k === q.length - 1 ? 'rear' : '' })) },
      { title: 'Served', items: served.map(x => ({ id: x.id + 'd', v: x.v, c: 'ok' })) },
    ], msg, line });
    snap('A queue is First-In-First-Out, like a line at a ticket counter.', null);
    for (const [op, v] of ops) {
      if (op === 'enq') { q.push({ id: 'q' + uid++, v }); snap(`enqueue("${v}"): ${v} joins at the rear.`, 0); }
      else if (op === 'peek') snap(`peek(): front is "${q[0].v}" (nobody leaves).`, 2, 'hl');
      else { snap(`dequeue(): "${q[0].v}" was first in, so is served first.`, 1, 'hl'); served.push(q.shift()); snap(`Served. ${q.length} waiting.`, 1); }
    }
    snap('✅ Both enqueue and dequeue are O(1).', null);
    return { type: 'boxes', frames };
  },
};

G.linkedlist = {
  fields: ['a'], input: { a: [1, 2, 3, 4, 5] },
  pseudo: ['prev = null, cur = head', 'while cur != null:', '  next = cur.next', '  cur.next = prev    // flip the arrow', '  prev = cur; cur = next', 'head = prev'],
  run({ a }) {
    const nodes = a.map((v, i) => ({ id: 'n' + i, v })), frames = [];
    let rev = [], rest = [...nodes];
    const snap = (msg, line, hl) => frames.push({ groups: [
      { title: 'Reversed part (prev → …)', arrows: true, nullEnd: true, items: rev.map(n => ({ id: n.id, v: n.v, c: n === hl?.prev ? 'ok' : '', tag: n === rev[0] ? 'prev' : '' })) },
      { title: 'Still to process (cur → …)', arrows: true, nullEnd: true, items: rest.map((n, k) => ({ id: n.id, v: n.v, c: k === 0 ? 'hl' : '', tag: k === 0 ? 'cur' : k === 1 ? 'next' : '' })) },
    ], msg, line });
    snap('Reverse a linked list by flipping every arrow, using three pointers: prev, cur, next.', 0);
    while (rest.length) {
      const cur = rest[0];
      snap(`Save next = ${rest[1] ? rest[1].v : 'null'} so we don't lose the rest of the list.`, 2);
      rest = rest.slice(1); rev = [cur, ...rev];
      snap(`Point ${cur.v}.next back to ${rev[1] ? rev[1].v : 'null'}; move prev and cur forward.`, 3, { prev: cur });
    }
    snap(`✅ head = prev = ${rev[0] ? rev[0].v : 'null'}. Reversed in O(n) time, O(1) extra memory.`, 5);
    return { type: 'boxes', frames };
  },
};

G.hash = {
  fields: ['a', 't'], tl: 'search key', input: { a: [15, 11, 27, 8, 12, 22, 33], t: 22 },
  pseudo: ['index = key % size', 'bucket = table[index]', 'insert: add key to that bucket (chaining)', 'search: look only inside that bucket'],
  run({ a, t }) {
    const m = 5, table = Array.from({ length: m }, () => []), frames = [];
    const snap = (msg, line, hlB, hlK, c) => frames.push({ groups: table.map((b, i) => ({ label: i + ':', arrows: true, items: b.map(k => ({ id: 'k' + k, v: k, c: k === hlK ? c || 'hl' : '' })) })), msg, line, vars: hlB != null ? { bucket: hlB } : {} });
    snap(`A hash table with ${m} buckets. The hash function key % ${m} tells us which bucket a key lives in.`, null);
    for (const k of a) {
      const i = ((k % m) + m) % m;
      snap(`${k} % ${m} = ${i} → bucket ${i}.`, 0, i);
      table[i].push(k);
      snap(table[i].length > 1 ? `Collision! Bucket ${i} already had keys, so ${k} is chained after them.` : `Insert ${k} into bucket ${i}.`, 2, i, k, table[i].length > 1 ? 'bad' : 'ok');
    }
    const i = ((t % m) + m) % m;
    snap(`Search ${t}: ${t} % ${m} = ${i}, so only look in bucket ${i}.`, 3, i);
    for (const k of table[i]) {
      if (k === t) { snap(`🎉 Found ${t}. Average O(1): we skipped every other bucket.`, 3, i, k, 'ok'); return { type: 'boxes', frames }; }
      snap(`${k} ≠ ${t}, next in the chain.`, 3, i, k);
    }
    snap(`${t} is not in the table.`, 3, i);
    return { type: 'boxes', frames };
  },
};

/* ---------- trees ---------- */
function bstInsert(root, v) {
  if (!root) return { v, l: null, r: null };
  let n = root; for (;;) {
    if (v === n.v) return root;
    if (v < n.v) { if (!n.l) { n.l = { v, l: null, r: null }; return root; } n = n.l; }
    else { if (!n.r) { n.r = { v, l: null, r: null }; return root; } n = n.r; }
  }
}
G.bst = {
  fields: ['a', 't'], tl: 'search', input: { a: [50, 30, 70, 20, 40, 60, 80, 35], t: 35 },
  pseudo: ['insert(x): start at root', '  if node is null: create node(x) here', '  if x < node.val: go left', '  else: go right', 'search(x): same path, stop when equal or null'],
  run({ a, t }) {
    const frames = []; let root = null;
    const snap = (msg, line, ns, es) => frames.push({ tree: clone(root), ns: ns || {}, es: es || {}, msg, line });
    frames.push({ tree: null, msg: 'Binary Search Tree rule: everything in the left subtree is smaller, everything in the right is bigger.' });
    for (const v of [...new Set(a)].slice(0, 12)) {
      let n = root, path = {}, es = {};
      while (n) {
        path[n.v] = 'cur';
        snap(`Insert ${v}: compare with ${n.v} → go ${v < n.v ? 'left' : 'right'}.`, v < n.v ? 2 : 3, { ...path }, { ...es });
        path[n.v] = 'vis';
        const nx = v < n.v ? n.l : n.r; if (nx) es[n.v + '-' + nx.v] = 'hl'; n = nx;
      }
      root = bstInsert(root, v);
      snap(`Place ${v} here.`, 1, { ...path, [v]: 'ok' }, es);
    }
    let n = root, es = {}, ns = {};
    while (n) {
      ns[n.v] = 'cur';
      if (n.v === t) { ns[n.v] = 'ok'; snap(`🎉 Found ${t}. We only looked at one node per level: O(height).`, 4, ns, es); return { type: 'tree', frames }; }
      snap(`Search ${t}: ${t} ${t < n.v ? '<' : '>'} ${n.v} → go ${t < n.v ? 'left' : 'right'}.`, 4, { ...ns }, { ...es });
      ns[n.v] = 'vis'; const nx = t < n.v ? n.l : n.r; if (nx) es[n.v + '-' + nx.v] = 'hl'; n = nx;
    }
    snap(`Reached null: ${t} is not in the tree.`, 4, ns, es);
    return { type: 'tree', frames };
  },
};

G.traversal = {
  fields: ['a'], input: { a: [4, 2, 6, 1, 3, 5, 7] },
  pseudo: ['inorder(n):   left, VISIT, right', 'preorder(n):  VISIT, left, right', 'postorder(n): left, right, VISIT', 'levelOrder:   queue, visit level by level'],
  run({ a }) {
    let root = null; for (const v of [...new Set(a)].slice(0, 12)) root = bstInsert(root, v);
    const frames = [], outs = { In: [], Pre: [], Post: [], Level: [] };
    const rows = () => Object.entries(outs).map(([k, v]) => ({ label: k, vals: v }));
    const snap = (ns, msg, line) => frames.push({ tree: root, ns: { ...ns }, msg, line, rows: rows() });
    snap({}, 'Four ways to visit every node of a tree. Watch the order each one produces.', null);
    const kinds = [['In', 0, 'In-order (left, node, right). On a BST this gives sorted order!'], ['Pre', 1, 'Pre-order (node, left, right). Useful to copy a tree.'], ['Post', 2, 'Post-order (left, right, node). Useful to delete a tree or compute sizes.']];
    for (const [k, line, intro] of kinds) {
      const ns = {}; snap(ns, intro, line);
      const go = n => {
        if (!n) return;
        if (k === 'Pre') { ns[n.v] = 'cur'; outs[k].push(n.v); snap(ns, `Visit ${n.v}`, line); ns[n.v] = 'vis'; }
        go(n.l);
        if (k === 'In') { ns[n.v] = 'cur'; outs[k].push(n.v); snap(ns, `Visit ${n.v}`, line); ns[n.v] = 'vis'; }
        go(n.r);
        if (k === 'Post') { ns[n.v] = 'cur'; outs[k].push(n.v); snap(ns, `Visit ${n.v}`, line); ns[n.v] = 'vis'; }
      };
      go(root);
    }
    const ns = {}; snap(ns, 'Level-order (BFS): use a queue, go level by level.', 3);
    const q = root ? [root] : [];
    while (q.length) { const n = q.shift(); ns[n.v] = 'cur'; outs.Level.push(n.v); snap(ns, `Visit ${n.v}, queue its children.`, 3); ns[n.v] = 'vis'; if (n.l) q.push(n.l); if (n.r) q.push(n.r); }
    snap(ns, '✅ All traversals take O(n): each node is visited exactly once.', null);
    return { type: 'tree', frames };
  },
};

/* ---------- graphs ---------- */
const GRAPH7 = {
  nodes: [{ id: 'A', x: 40, y: 70 }, { id: 'B', x: 130, y: 30 }, { id: 'C', x: 130, y: 130 }, { id: 'D', x: 220, y: 60 }, { id: 'E', x: 220, y: 180 }, { id: 'F', x: 305, y: 120 }, { id: 'G', x: 50, y: 195 }],
  edges: [{ a: 'A', b: 'B' }, { a: 'A', b: 'C' }, { a: 'A', b: 'G' }, { a: 'B', b: 'D' }, { a: 'C', b: 'D' }, { a: 'C', b: 'E' }, { a: 'D', b: 'F' }, { a: 'E', b: 'F' }],
};
const WGRAPH = {
  nodes: [{ id: 'A', x: 40, y: 115 }, { id: 'B', x: 130, y: 40 }, { id: 'C', x: 130, y: 190 }, { id: 'D', x: 225, y: 40 }, { id: 'E', x: 225, y: 190 }, { id: 'F', x: 305, y: 115 }],
  edges: [{ a: 'A', b: 'B', w: 4 }, { a: 'A', b: 'C', w: 2 }, { a: 'B', b: 'C', w: 1 }, { a: 'B', b: 'D', w: 5 }, { a: 'C', b: 'E', w: 10 }, { a: 'C', b: 'D', w: 8 }, { a: 'D', b: 'E', w: 2 }, { a: 'D', b: 'F', w: 6 }, { a: 'E', b: 'F', w: 3 }],
};
const withLabels = (g, labels) => labels ? { ...g, nodes: g.nodes.map(n => ({ ...n, label: labels[n.id] || n.id })) } : g;
const adj = (g, directed) => {
  const m = {}; g.nodes.forEach(n => m[n.id] = []);
  g.edges.forEach(e => { m[e.a].push({ to: e.b, w: e.w }); if (!directed) m[e.b].push({ to: e.a, w: e.w }); });
  Object.values(m).forEach(l => l.sort((x, y) => x.to.localeCompare(y.to)));
  return m;
};
const lab = (spec, id) => (spec.nodes.find(n => n.id === id).label) || id;

G.bfs = {
  fields: [], input: {},
  pseudo: ['queue = [start]; mark start', 'while queue not empty:', '  u = queue.popFront()', '  for v in neighbours(u):', '    if v not seen: mark v; queue.push(v)'],
  run({ labels, start = 'A' } = {}) {
    const spec = withLabels(GRAPH7, labels), A = adj(spec), ns = {}, es = {}, frames = [], seen = new Set([start]), order = [], dist = { [start]: 0 };
    const q = [start], L = id => lab(spec, id);
    const snap = (msg, line) => frames.push({ ns: { ...ns }, es: { ...es }, sub: { ...dist }, msg, line, rows: [{ label: 'queue', vals: q.map(L) }, { label: 'order', vals: order.map(L) }] });
    ns[start] = 'front'; snap(`Breadth-First Search from ${L(start)}: explore in rings, all nodes 1 step away, then 2 steps, ... (small numbers = steps from start)`, 0);
    while (q.length) {
      const u = q.shift(); ns[u] = 'cur'; order.push(u); snap(`Take ${L(u)} from the front of the queue.`, 2);
      for (const { to: v } of A[u]) {
        if (!seen.has(v)) { seen.add(v); q.push(v); ns[v] = 'front'; dist[v] = dist[u] + 1; es[u + '-' + v] = 'ok'; snap(`${L(v)} is new: mark it and add it to the queue (distance ${dist[v]}).`, 4); }
        else if (ns[v] === 'front') snap(`${L(v)} is already in the queue, skip.`, 3);
      }
      ns[u] = 'vis';
    }
    snap(`✅ Done. Green edges form the shortest-path tree: BFS finds the fewest-steps route in an unweighted graph. O(V + E).`, null);
    return { type: 'graph', frames, spec };
  },
};

G.dfs = {
  fields: [], input: {},
  pseudo: ['dfs(u):', '  mark u visited', '  for v in neighbours(u):', '    if v not visited: dfs(v)', '  // done with u: backtrack'],
  run({ labels, start = 'A' } = {}) {
    const spec = withLabels(GRAPH7, labels), A = adj(spec), ns = {}, es = {}, frames = [], order = [], stack = [], L = id => lab(spec, id);
    const snap = (msg, line) => frames.push({ ns: { ...ns }, es: { ...es }, msg, line, rows: [{ label: 'call stack', vals: stack.map(L) }, { label: 'order', vals: order.map(L) }] });
    snap(`Depth-First Search from ${L(start)}: go as deep as possible along one path, then backtrack.`, null);
    const dfs = u => {
      ns[u] = 'cur'; order.push(u); stack.push(u); snap(`Visit ${L(u)}.`, 1);
      for (const { to: v } of A[u]) {
        if (!ns[v]) { es[u + '-' + v] = 'ok'; snap(`${L(v)} not visited: go deeper.`, 3); ns[u] = 'vis'; dfs(v); ns[u] = 'cur'; snap(`Back at ${L(u)}.`, 2); }
      }
      stack.pop(); ns[u] = 'vis'; snap(`All neighbours of ${L(u)} done: backtrack.`, 4);
    };
    dfs(start);
    snap('✅ Every reachable node visited. O(V + E). DFS is the base of cycle detection, topological sort and maze solving.', null);
    return { type: 'graph', frames, spec };
  },
};

G.dijkstra = {
  fields: [], input: {},
  pseudo: ['dist[start] = 0, all others = ∞', 'pick the unvisited node u with the smallest dist', 'for each edge u→v with weight w:', '  if dist[u] + w < dist[v]: dist[v] = dist[u] + w', 'mark u done; repeat until all done'],
  run({ labels, start = 'A' } = {}) {
    const spec = withLabels(WGRAPH, labels), A = adj(spec), ns = {}, es = {}, frames = [], L = id => lab(spec, id);
    const dist = {}, prev = {}, done = new Set();
    spec.nodes.forEach(n => dist[n.id] = Infinity); dist[start] = 0;
    const sub = () => Object.fromEntries(Object.entries(dist).map(([k, v]) => [k, v === Infinity ? INF : v]));
    const snap = (msg, line) => frames.push({ ns: { ...ns }, es: { ...es }, sub: sub(), msg, line, vars: {} });
    snap(`Dijkstra: shortest distances from ${L(start)}. Numbers above nodes = best known distance.`, 0);
    while (done.size < spec.nodes.length) {
      let u = null; for (const n of spec.nodes) if (!done.has(n.id) && (u === null || dist[n.id] < dist[u])) u = n.id;
      if (dist[u] === Infinity) break;
      ns[u] = 'cur'; snap(`Closest unfinished node: ${L(u)} (distance ${dist[u]}).`, 1);
      for (const { to: v, w } of A[u]) {
        if (done.has(v)) continue;
        const k = u + '-' + v, old = es[k]; es[k] = 'hl';
        if (dist[u] + w < dist[v]) {
          const was = dist[v] === Infinity ? INF : dist[v];
          dist[v] = dist[u] + w;
          if (prev[v]) { es[prev[v] + '-' + v] = ''; es[v + '-' + prev[v]] = ''; }
          prev[v] = u; ns[v] = 'front';
          snap(`Via ${L(u)}: ${dist[u]} + ${w} = ${dist[v]} < ${was}. Update ${L(v)}!`, 3);
        } else snap(`Via ${L(u)}: ${dist[u]} + ${w} = ${dist[u] + w}, not better than ${dist[v]}.`, 3);
        es[k] = old || '';
      }
      done.add(u); ns[u] = 'vis';
      if (prev[u]) es[prev[u] + '-' + u] = 'ok';
      snap(`${L(u)} is final: no shorter path can exist.`, 4);
    }
    Object.keys(ns).forEach(k => ns[k] = 'ok');
    snap('✅ All shortest distances found. Green edges = shortest-path tree. O((V + E) log V) with a priority queue.', null);
    return { type: 'graph', frames, spec };
  },
};

const DAG = {
  directed: true,
  nodes: [{ id: 'A', x: 40, y: 50 }, { id: 'B', x: 40, y: 170 }, { id: 'C', x: 150, y: 50 }, { id: 'D', x: 150, y: 170 }, { id: 'E', x: 250, y: 110 }, { id: 'F', x: 310, y: 200 }],
  edges: [{ a: 'A', b: 'C' }, { a: 'B', b: 'C' }, { a: 'B', b: 'D' }, { a: 'C', b: 'E' }, { a: 'D', b: 'E' }, { a: 'E', b: 'F' }, { a: 'D', b: 'F' }],
};
G.topo = {
  fields: [], input: {},
  pseudo: ['indeg[v] = number of arrows into v', 'queue = all nodes with indeg 0', 'while queue: u = pop; add u to order', '  for v in out(u): indeg[v]--', '    if indeg[v] == 0: push v'],
  run({ labels } = {}) {
    const spec = withLabels(DAG, labels), A = adj(spec, true), ns = {}, es = {}, frames = [], order = [], L = id => lab(spec, id);
    const indeg = {}; spec.nodes.forEach(n => indeg[n.id] = 0); spec.edges.forEach(e => indeg[e.b]++);
    const q = spec.nodes.filter(n => !indeg[n.id]).map(n => n.id);
    const snap = (msg, line) => frames.push({ ns: { ...ns }, es: { ...es }, sub: Object.fromEntries(Object.entries(indeg).filter(([k]) => !order.includes(k)).map(([k, v]) => [k, 'in:' + v])), msg, line, rows: [{ label: 'ready', vals: q.map(L) }, { label: 'order', vals: order.map(L) }] });
    q.forEach(x => ns[x] = 'front');
    snap('Topological sort (Kahn): order tasks so every arrow goes from earlier to later. "in:" = how many tasks must finish first.', 0);
    snap(`Nodes with nothing before them can start: ${q.map(L).join(', ')}.`, 1);
    while (q.length) {
      const u = q.shift(); ns[u] = 'cur'; order.push(u); snap(`Do ${L(u)}.`, 2);
      for (const { to: v } of A[u]) {
        indeg[v]--; es[u + '-' + v] = 'ok';
        if (indeg[v] === 0) { q.push(v); ns[v] = 'front'; snap(`${L(v)} has no more prerequisites: it's ready.`, 4); }
        else snap(`${L(v)} still waits for ${indeg[v]} more.`, 3);
      }
      ns[u] = 'vis';
    }
    snap(order.length === spec.nodes.length ? `✅ Valid order: ${order.map(L).join(' → ')}. O(V + E).` : '❌ A cycle exists, so no valid order.', null);
    return { type: 'graph', frames, spec };
  },
};

G.kruskal = {
  fields: [], input: {},
  pseudo: ['sort edges by weight', 'for edge (u, v, w) in that order:', '  if find(u) != find(v):   // different groups', '    add edge to tree; union(u, v)', '  else: skip (it would make a loop)'],
  run({ labels } = {}) {
    const spec = withLabels(WGRAPH, labels), frames = [], es = {}, ns = {}, parent = {}, L = id => lab(spec, id);
    spec.nodes.forEach(n => parent[n.id] = n.id);
    const find = x => parent[x] === x ? x : (parent[x] = find(parent[x]));
    const edges = [...spec.edges].sort((a, b) => a.w - b.w); let total = 0, picked = 0;
    const snap = (msg, line) => frames.push({ ns: { ...ns }, es: { ...es }, sub: Object.fromEntries(spec.nodes.map(n => [n.id, 'g' + find(n.id)])), msg, line, rows: [{ label: 'edges', vals: edges.map(e => `${L(e.a)}${L(e.b)}:${e.w}`), hl: Object.fromEntries(edges.map((e, i) => [i, es[e.a + '-' + e.b] || ''])) }] });
    snap('Kruskal: build the cheapest network that connects every node (Minimum Spanning Tree). Labels above nodes show which group each node is in.', 0);
    for (const e of edges) {
      const k = e.a + '-' + e.b; es[k] = 'hl'; snap(`Next cheapest edge: ${L(e.a)}–${L(e.b)} (${e.w}).`, 1);
      if (find(e.a) !== find(e.b)) { parent[find(e.a)] = find(e.b); es[k] = 'ok'; total += e.w; picked++; ns[e.a] = ns[e.b] = 'vis'; snap(`Different groups, so add it. Total = ${total}.`, 3); }
      else { es[k] = 'dim'; snap(`${L(e.a)} and ${L(e.b)} are already connected: adding it makes a loop. Skip.`, 4); }
      if (picked === spec.nodes.length - 1) break;
    }
    snap(`✅ MST done: ${picked} edges, total cost ${total}. O(E log E) for the sort.`, null);
    return { type: 'graph', frames, spec };
  },
};

/* ---------- backtracking ---------- */
G.nqueens = {
  fields: ['t'], tl: 'board size n (4–6)', input: { t: 4 },
  pseudo: ['place(row):', '  if row == n: solution found!', '  for col = 0 to n-1:', '    if safe(row, col):', '      put queen; place(row + 1)', '      remove queen   // backtrack'],
  run({ t }) {
    const n = Math.max(4, Math.min(6, Math.round(t) || 4)), cols = [], frames = []; let tries = 0;
    const board = (hl) => {
      const cells = Array.from({ length: n }, () => Array(n).fill(''));
      cols.forEach((c, r) => cells[r][c] = '♛');
      return { cells, cls: hl || {}, board: true };
    };
    const snap = (msg, line, hl) => frames.push({ ...board(hl), msg, line, vars: { tries } });
    snap(`Place ${n} queens so none attack each other (same row, column or diagonal).`, 0);
    const safe = (r, c) => cols.every((cc, rr) => cc !== c && Math.abs(cc - c) !== r - rr);
    const place = r => {
      if (r === n) { const hl = {}; cols.forEach((c, rr) => hl[rr + ',' + c] = 'ok'); snap(`🎉 Solution found after ${tries} tries!`, 1, hl); return true; }
      for (let c = 0; c < n; c++) {
        tries++;
        if (!safe(r, c)) { snap(`Row ${r}, col ${c}: attacked ✗`, 3, { [r + ',' + c]: 'bad' }); continue; }
        cols.push(c); snap(`Row ${r}, col ${c} is safe: place a queen.`, 4, { [r + ',' + c]: 'hl' });
        if (place(r + 1)) return true;
        cols.pop(); snap(`Dead end below. Remove queen from row ${r}, col ${c} and try the next column.`, 5, { [r + ',' + c]: 'bad' });
      }
      return false;
    };
    place(0);
    return { type: 'grid', frames };
  },
};

/* ---------- dynamic programming ---------- */
G.fib = {
  fields: ['t'], tl: 'n (2–15)', input: { t: 8 },
  pseudo: ['dp[0] = 0, dp[1] = 1', 'for i = 2 to n:', '  dp[i] = dp[i-1] + dp[i-2]', 'return dp[n]'],
  run({ t }) {
    const n = Math.max(2, Math.min(15, Math.round(t))), dp = Array(n + 1).fill(null), frames = [];
    const snap = (msg, line, cls) => frames.push({ cells: [dp.map(v => v)], colH: dp.map((_, i) => i), cls: cls || {}, msg, line });
    dp[0] = 0; dp[1] = 1;
    snap(`Plain recursion recomputes the same values again and again (exponential!). DP fills a table once, left to right.`, 0, { '0,0': 'ok', '0,1': 'ok' });
    for (let i = 2; i <= n; i++) {
      dp[i] = dp[i - 1] + dp[i - 2];
      snap(`dp[${i}] = dp[${i - 1}] + dp[${i - 2}] = ${dp[i - 1]} + ${dp[i - 2]} = ${dp[i]}`, 2, { ['0,' + i]: 'hl', ['0,' + (i - 1)]: 'src', ['0,' + (i - 2)]: 'src' });
    }
    snap(`✅ fib(${n}) = ${dp[n]} in O(n) time instead of O(2ⁿ).`, 3, { ['0,' + n]: 'ok' });
    return { type: 'grid', frames };
  },
};

G.coin = {
  fields: ['a', 't'], al: 'coins', tl: 'amount (1–15)', input: { a: [1, 3, 4], t: 6 },
  pseudo: ['dp[0] = 0, dp[x] = ∞ for x > 0', 'for x = 1 to amount:', '  for c in coins:', '    if c <= x: dp[x] = min(dp[x], dp[x-c] + 1)', 'return dp[amount]'],
  run({ a, t }) {
    const coins = [...new Set(a.filter(c => c > 0))].sort((x, y) => x - y).slice(0, 5), amt = Math.max(1, Math.min(15, Math.round(t)));
    const dp = Array(amt + 1).fill(Infinity), frames = []; dp[0] = 0;
    const show = () => [dp.map(v => v === Infinity ? INF : v)];
    const snap = (msg, line, cls) => frames.push({ cells: show(), colH: dp.map((_, i) => i), rowH: ['coins'], cls: cls || {}, msg, line, vars: { coins: coins.join(',') } });
    snap(`Fewest coins to make each amount 0..${amt} with coins [${coins.join(', ')}]. Greedy can fail here; DP never does.`, 0, { '0,0': 'ok' });
    for (let x = 1; x <= amt; x++) {
      for (const c of coins) {
        if (c > x) continue;
        const cand = dp[x - c] + 1;
        if (cand < dp[x]) { dp[x] = cand; snap(`Amount ${x}: use coin ${c} + best for ${x - c} (${dp[x - c]}) = ${cand} coins. Better!`, 3, { ['0,' + x]: 'hl', ['0,' + (x - c)]: 'src' }); }
        else snap(`Amount ${x}: coin ${c} gives ${cand === Infinity ? INF : cand}, not better than ${dp[x]}.`, 3, { ['0,' + x]: 'hl', ['0,' + (x - c)]: 'src' });
      }
    }
    snap(dp[amt] === Infinity ? `❌ Amount ${amt} can't be made with these coins.` : `✅ Minimum coins for ${amt} = ${dp[amt]}. O(amount × coins).`, 4, { ['0,' + amt]: dp[amt] === Infinity ? 'bad' : 'ok' });
    return { type: 'grid', frames };
  },
};

G.knapsack = {
  fields: ['t'], tl: 'bag capacity (1–10)', input: { t: 7, items: [{ n: '📷', w: 1, v: 1 }, { n: '💻', w: 3, v: 4 }, { n: '🎧', w: 4, v: 5 }, { n: '📚', w: 5, v: 7 }] },
  pseudo: ['dp[i][w] = best value using first i items, capacity w', 'if item i is too heavy: dp[i][w] = dp[i-1][w]', 'else: dp[i][w] = max(dp[i-1][w],          // skip it', '                   val[i] + dp[i-1][w-wt[i]]) // take it', 'answer = dp[n][W]'],
  run({ t, items }) {
    items = items || G.knapsack.input.items;
    const W = Math.max(1, Math.min(10, Math.round(t))), n = items.length, frames = [];
    const dp = Array.from({ length: n + 1 }, () => Array(W + 1).fill(null)); dp[0] = dp[0].map(() => 0);
    const rowH = ['none', ...items.map(it => `${it.n} w${it.w} $${it.v}`)];
    const snap = (msg, line, cls) => frames.push({ cells: clone(dp), colH: dp[0].map((_, i) => i), rowH, cls: cls || {}, msg, line });
    snap(`0/1 knapsack: bag holds weight ${W}. Each item is taken whole or not at all. Columns = capacity, rows = items allowed.`, 0);
    for (let i = 1; i <= n; i++) {
      const { w, v, n: nm } = items[i - 1];
      for (let c = 0; c <= W; c++) {
        if (w > c) { dp[i][c] = dp[i - 1][c]; snap(`${nm} (w${w}) doesn't fit in capacity ${c}: copy from above = ${dp[i][c]}.`, 1, { [i + ',' + c]: 'hl', [(i - 1) + ',' + c]: 'src' }); }
        else {
          const skip = dp[i - 1][c], take = v + dp[i - 1][c - w]; dp[i][c] = Math.max(skip, take);
          snap(`Cap ${c}: skip ${nm} = ${skip}, take ${nm} = ${v} + ${dp[i - 1][c - w]} = ${take}. Best = ${dp[i][c]}.`, take > skip ? 3 : 2, { [i + ',' + c]: 'hl', [(i - 1) + ',' + c]: 'src', [(i - 1) + ',' + (c - w)]: 'src' });
        }
      }
    }
    const cls = {}, picked = []; let c = W;
    for (let i = n; i > 0; i--) { cls[i + ',' + c] = 'ok'; if (dp[i][c] !== dp[i - 1][c]) { picked.push(items[i - 1].n); c -= items[i - 1].w; } }
    snap(`✅ Best value = ${dp[n][W]}, taking ${picked.reverse().join(' ') || 'nothing'}. O(n × W).`, 4, cls);
    return { type: 'grid', frames };
  },
};

G.lcs = {
  fields: ['s', 's2'], sl: 'text A', s2l: 'text B', input: { s: 'ABCBDAB', s2: 'BDCABA' },
  pseudo: ['if A[i] == B[j]: dp[i][j] = dp[i-1][j-1] + 1', 'else: dp[i][j] = max(dp[i-1][j], dp[i][j-1])', 'answer = dp[n][m]; walk back to read the letters'],
  run({ s, s2 }) {
    const A = (s || '').slice(0, 9).toUpperCase(), B = (s2 || '').slice(0, 9).toUpperCase(), n = A.length, m = B.length, frames = [];
    const dp = Array.from({ length: n + 1 }, (_, i) => Array.from({ length: m + 1 }, (_, j) => (i && j) ? null : 0));
    const snap = (msg, line, cls) => frames.push({ cells: clone(dp), colH: ['-', ...B], rowH: ['-', ...A], cls: cls || {}, msg, line });
    snap(`Longest Common Subsequence of "${A}" and "${B}": letters in the same order, not necessarily side by side.`, null);
    for (let i = 1; i <= n; i++) for (let j = 1; j <= m; j++) {
      if (A[i - 1] === B[j - 1]) { dp[i][j] = dp[i - 1][j - 1] + 1; snap(`${A[i - 1]} = ${B[j - 1]}: match! diagonal + 1 = ${dp[i][j]}`, 0, { [i + ',' + j]: 'ok', [(i - 1) + ',' + (j - 1)]: 'src' }); }
      else { dp[i][j] = Math.max(dp[i - 1][j], dp[i][j - 1]); snap(`${A[i - 1]} ≠ ${B[j - 1]}: best of up (${dp[i - 1][j]}) or left (${dp[i][j - 1]}) = ${dp[i][j]}`, 1, { [i + ',' + j]: 'hl', [(i - 1) + ',' + j]: 'src', [i + ',' + (j - 1)]: 'src' }); }
    }
    let i = n, j = m, out = ''; const cls = {};
    while (i && j) { cls[i + ',' + j] = 'hl'; if (A[i - 1] === B[j - 1]) { out = A[i - 1] + out; cls[i + ',' + j] = 'ok'; i--; j--; } else if (dp[i - 1][j] >= dp[i][j - 1]) i--; else j--; }
    snap(`✅ LCS length ${dp[n][m]}: "${out}". Green cells on the path are the matched letters. O(n × m).`, 2, cls);
    return { type: 'grid', frames };
  },
};

/* ---------- greedy ---------- */
G.activity = {
  fields: [], input: { items: [[1, 4], [3, 5], [0, 6], [5, 7], [3, 9], [5, 9], [6, 10], [8, 11], [8, 12], [2, 14], [12, 16]] },
  pseudo: ['sort activities by end time', 'last_end = 0', 'for each activity (s, e):', '  if s >= last_end: pick it; last_end = e', '  else: skip (overlaps)'],
  run({ items, names } = {}) {
    items = (items || G.activity.input.items).map(([s, e], k) => ({ id: 'v' + k, s, e, label: (names ? names[k] + ' ' : '') + `${s}–${e}` })).sort((x, y) => x.e - y.e);
    const max = Math.max(...items.map(x => x.e)), cls = {}, frames = []; let last = 0, cnt = 0;
    const snap = (msg, line) => frames.push({ items, max, cls: { ...cls }, msg, line, vars: { last_end: last, picked: cnt } });
    snap('Fit the most activities into one room. Greedy idea: always take the one that finishes first; it leaves the most time for the rest. (Sorted by end time.)', 0);
    for (const it of items) {
      cls[it.id] = 'hl'; snap(`Activity ${it.s}–${it.e}: does it start after ${last}?`, 2);
      if (it.s >= last) { cls[it.id] = 'ok'; last = it.e; cnt++; snap(`Yes, pick it. Room is now busy until ${last}.`, 3); }
      else { cls[it.id] = 'bad'; snap(`No, it overlaps. Skip.`, 4); }
    }
    snap(`✅ ${cnt} activities picked. O(n log n) for the sort, then one pass.`, null);
    return { type: 'intervals', frames };
  },
};
