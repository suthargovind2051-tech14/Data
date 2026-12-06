/* Roadmap: levels of tasks from beginner to advanced.
   Task kinds: lesson (auto-done when the lesson is completed), quiz (auto when the
   quiz is passed), lab (auto when the training lab is done), manual (tick yourself). */
const L = (algo) => ({ id: 'l-' + algo, kind: 'lesson', algo });
const Q = (algo) => ({ id: 'q-' + algo, kind: 'quiz', algo });
const LAB = (algo) => ({ id: 'lab-' + algo, kind: 'lab', algo });
const M = (id, text, diff) => ({ id: 'm-' + id, kind: 'manual', text, diff });

const ROADMAP = [
  { name: 'Foundations', level: 'Beginner', icon: '🌱', goal: 'Learn how to measure speed and search data.', tasks: [
    { id: 'c-bigo', kind: 'concept', concept: 'bigo' }, { id: 'c-recipe', kind: 'concept', concept: 'recipe' },
    L('linear'), L('binary'), Q('binary'), M('f1', 'Solve: Search insert position', 'Easy'), M('f2', 'Solve: Count occurrences of a number', 'Easy'),
  ] },
  { name: 'First Sorting Algorithms', level: 'Beginner', icon: '📊', goal: 'Understand swaps, passes and O(n²).', tasks: [
    L('bubble'), L('selection'), L('insertion'), Q('bubble'), Q('insertion'), M('s1', 'Solve: Move zeroes to the end', 'Easy'),
  ] },
  { name: 'Array Techniques', level: 'Beginner', icon: '🧮', goal: 'Replace nested loops with smart one-pass patterns.', tasks: [
    L('twoptr'), L('prefix'), L('window'), L('kadane'), LAB('twoptr'), LAB('window'),
    M('a1', 'Solve: Two sum II (sorted input)', 'Medium'), M('a2', 'Solve: Maximum subarray', 'Medium'), M('a3', 'Solve: Longest substring without repeating characters', 'Medium'),
  ] },
  { name: 'Stacks, Queues, Lists, Hashing', level: 'Beginner', icon: '📦', goal: 'The building blocks of every program.', tasks: [
    L('stack'), L('queue'), L('linkedlist'), L('hash'), Q('hash'), LAB('stack'),
    M('d1', 'Solve: Valid parentheses', 'Easy'), M('d2', 'Solve: Reverse linked list', 'Easy'), M('d3', 'Solve: Two sum (hash map)', 'Easy'), M('d4', 'Solve: Group anagrams', 'Medium'),
  ] },
  { name: 'Fast Sorting', level: 'Intermediate', icon: '⚡', goal: 'Divide and conquer, heaps, and beating O(n log n).', tasks: [
    L('merge'), L('quick'), L('heap'), L('counting'), Q('merge'), Q('quick'), LAB('heap'),
    M('fs1', 'Solve: Merge two sorted lists', 'Easy'), M('fs2', 'Solve: Kth largest element', 'Medium'), M('fs3', 'Solve: Top K frequent elements', 'Medium'),
  ] },
  { name: 'Trees', level: 'Intermediate', icon: '🌳', goal: 'Recursion on structures with branches.', tasks: [
    L('traversal'), L('bst'), Q('bst'), LAB('traversal'),
    M('t1', 'Solve: Maximum depth of binary tree', 'Easy'), M('t2', 'Solve: Level order traversal', 'Medium'), M('t3', 'Solve: Validate binary search tree', 'Medium'),
  ] },
  { name: 'Graphs', level: 'Intermediate', icon: '🕸️', goal: 'Model the world as nodes and edges.', tasks: [
    L('bfs'), L('dfs'), L('topo'), Q('bfs'), LAB('bfs'), LAB('topo'),
    M('g1', 'Solve: Number of islands', 'Medium'), M('g2', 'Solve: Rotting oranges', 'Medium'), M('g3', 'Solve: Course schedule', 'Medium'),
  ] },
  { name: 'Dynamic Programming', level: 'Advanced', icon: '🧩', goal: 'Break problems into overlapping subproblems.', tasks: [
    L('fib'), L('coin'), L('knapsack'), L('lcs'), Q('coin'), Q('knapsack'), LAB('coin'),
    M('dp1', 'Solve: Climbing stairs', 'Easy'), M('dp2', 'Solve: House robber', 'Medium'), M('dp3', 'Solve: Coin change', 'Medium'), M('dp4', 'Solve: Edit distance', 'Medium'),
  ] },
  { name: 'Advanced Graphs, Greedy, Backtracking', level: 'Advanced', icon: '🚀', goal: 'Weighted paths, cheapest networks, exhaustive search.', tasks: [
    L('dijkstra'), L('kruskal'), L('activity'), L('nqueens'), Q('dijkstra'), LAB('dijkstra'), LAB('kruskal'),
    M('x1', 'Solve: Network delay time', 'Medium'), M('x2', 'Solve: Non-overlapping intervals', 'Medium'), M('x3', 'Solve: Subsets / Permutations', 'Medium'), M('x4', 'Solve: N-Queens', 'Hard'),
  ] },
  { name: 'Interview Ready', level: 'Advanced', icon: '🏆', goal: 'Put it all together under time pressure.', tasks: [
    { id: 'drill-8', kind: 'drill' }, { id: 'c-patterns', kind: 'concept', concept: 'patterns' },
    M('i1', 'Solve 5 mixed problems, 30 minutes each, without hints', 'Medium'), M('i2', 'Explain 3 algorithms out loud as if teaching a friend', 'Medium'), M('i3', 'Do one mock interview with a friend', 'Hard'),
  ] },
];

/* Short concept lessons shown from Learn and the Roadmap. */
const CONCEPTS = {
  bigo: {
    title: 'Big-O: how fast is fast?', icon: '⏱️',
    html: `<p>Big-O describes how the <b>work grows</b> when the input gets bigger. We ignore constants and keep the fastest-growing part.</p>
      <div class="card" id="growth"></div>
      <h3>Common speeds (n = 1,000,000)</h3>
      <ul class="dots">
        <li><span class="kbd">O(1)</span> constant: 1 step. Array index, hash lookup.</li>
        <li><span class="kbd">O(log n)</span> ~20 steps. Binary search.</li>
        <li><span class="kbd">O(n)</span> 1,000,000 steps. One loop.</li>
        <li><span class="kbd">O(n log n)</span> ~20,000,000. Good sorting.</li>
        <li><span class="kbd">O(n²)</span> 1,000,000,000,000. Nested loops: too slow!</li>
        <li><span class="kbd">O(2ⁿ)</span> impossible beyond n ≈ 40. Plain recursion on subsets.</li>
      </ul>
      <h3>Quick rules</h3>
      <ul class="dots"><li>Loop over n items → O(n).</li><li>Loop inside a loop → O(n²).</li><li>Halving each step → O(log n).</li><li>Drop constants: O(2n) = O(n).</li><li>Space complexity counts extra memory the same way.</li></ul>
      <div class="card tipbox"><b>Rule of thumb for coding tests:</b> a computer does about 10⁸ simple steps per second. n = 10⁵ → O(n²) = 10¹⁰ is too slow; aim for O(n log n).</div>`,
  },
  recipe: {
    title: 'How to solve any problem (easy recipe)', icon: '🧭',
    html: `<ol class="steps">
      <li><b>Understand.</b> Repeat the problem in your own words. What is the input, what is the output?</li>
      <li><b>Examples.</b> Work 2–3 small examples by hand, including edge cases (empty, one item, duplicates, negatives).</li>
      <li><b>Brute force first.</b> Write the simplest correct idea, even if slow. Know its Big-O.</li>
      <li><b>Spot the pattern.</b> Use the cheat sheet: sorted? → binary search / two pointers. Contiguous? → sliding window. "Seen before?" → hash map. Fewest steps? → BFS. Ways/min/max with repeats? → DP.</li>
      <li><b>Optimize.</b> Find the repeated work in brute force and remove it (cache it, sort first, use a better structure).</li>
      <li><b>Code it cleanly.</b> Good names, small helper functions.</li>
      <li><b>Test.</b> Run your examples by hand line by line. Check off-by-one and empty input.</li>
    </ol>
    <div class="card analogy">💡 In every lesson, use the <b>Animate</b> tab to "run" the algorithm by hand, the same skill you need in step 7.</div>`,
  },
  patterns: {
    title: 'Pattern cheat sheet', icon: '🗺️',
    html: `<table class="dp" style="border-spacing:0 6px;width:100%">
      ${[
        ['Sorted array, find item', 'Binary search'], ['Sorted array, pair/triplet sum', 'Two pointers'], ['Contiguous subarray/substring', 'Sliding window'],
        ['Many range-sum queries', 'Prefix sum'], ['Max subarray sum', 'Kadane'], ['Seen before / count / lookup', 'Hash map / set'],
        ['Matching brackets, undo, next greater', 'Stack'], ['Process in arrival order, levels', 'Queue / BFS'], ['Top-k, always the min/max next', 'Heap'],
        ['Fewest steps, unweighted', 'BFS'], ['Explore all / connected parts', 'DFS'], ['Weighted shortest path', 'Dijkstra'],
        ['Prerequisites / order', 'Topological sort'], ['Connect all cheaply / groups', 'Kruskal + Union-Find'], ['All combinations / puzzles', 'Backtracking'],
        ['Count ways / min / max with overlapping subproblems', 'Dynamic programming'], ['Local best choice provably safe (intervals)', 'Greedy'],
      ].map(([a, b]) => `<tr><td style="text-align:left;padding:8px;background:var(--card)">${a}</td><td style="text-align:left;padding:8px;background:var(--card);color:var(--brand)">${b}</td></tr>`).join('')}
    </table>`,
  },
};
