/* Lesson content, part 3: graphs, backtracking, dynamic programming, greedy. */
add({
  id: 'bfs', name: 'Breadth-First Search', cat: 'graph', level: 'Intermediate',
  tc: ['O(V+E)', 'O(V+E)', 'O(V+E)'], sc: 'O(V)',
  short: 'Explore a graph ring by ring with a queue; finds fewest-steps paths.',
  idea: 'Start at one node. Visit all its neighbours, then their neighbours, and so on, using a queue. Because nodes are reached in order of distance, BFS finds the shortest path (fewest edges) in an unweighted graph.',
  analogy: 'Ripples in a pond spreading out from where the stone fell.',
  steps: ['Put the start in a queue and mark it seen.', 'Pop the front node u.', 'For each neighbour v not seen: mark it, record dist[v] = dist[u] + 1, push it.', 'Repeat until the queue is empty.'],
  when: ['Shortest path when every edge costs the same.', 'Spreading processes: rotting oranges, fire, infection.', 'Level-by-level problems, word ladder.', 'Grids: each cell is a node, 4 neighbours.'],
  tips: ['Mark nodes when you push them, not when you pop them, or nodes get queued many times.', 'Multi-source BFS: put all starting points in the queue at once.'],
  mistakes: ['Using DFS for shortest paths (DFS does not give shortest).', 'Marking visited too late.', 'Forgetting grid bounds.'],
  code: {
    py: raw`from collections import deque

def bfs(graph, start):
    dist = {start: 0}
    q = deque([start])
    while q:
        u = q.popleft()
        for v in graph[u]:
            if v not in dist:
                dist[v] = dist[u] + 1
                q.append(v)
    return dist`,
    cpp: raw`vector<int> bfs(const vector<vector<int>>& g, int start) {
    vector<int> dist(g.size(), -1);
    queue<int> q; q.push(start); dist[start] = 0;
    while (!q.empty()) {
        int u = q.front(); q.pop();
        for (int v : g[u])
            if (dist[v] == -1) { dist[v] = dist[u] + 1; q.push(v); }
    }
    return dist;
}`,
    java: raw`static int[] bfs(List<List<Integer>> g, int start) {
    int[] dist = new int[g.size()];
    Arrays.fill(dist, -1); dist[start] = 0;
    Deque<Integer> q = new ArrayDeque<>(); q.add(start);
    while (!q.isEmpty()) {
        int u = q.poll();
        for (int v : g.get(u))
            if (dist[v] == -1) { dist[v] = dist[u] + 1; q.add(v); }
    }
    return dist;
}`,
  },
  real: [
    { t: 'Social networks', d: '"People you may know" = friends of friends (distance 2).' },
    { t: 'GPS on a metro map', d: 'Fewest stations between two stops.' },
    { t: 'Web crawlers', d: 'Visit pages level by level from a starting page.' },
    { t: 'Games', d: 'Shortest moves for a character on a grid.' },
  ],
  scenario: { title: 'Degrees of connection on a social app', story: 'Who is 1 step and 2 steps away from you in the friend network? Nodes are people.', input: { labels: { A: 'You', B: 'Ria', C: 'Sam', D: 'Tom', E: 'Uma', F: 'Vik', G: 'Zoe' } }, takeaway: 'Unweighted "fewest steps" → BFS.' },
  quiz: [
    { q: 'BFS uses which data structure?', o: ['Stack', 'Queue', 'Heap', 'Tree'], a: 1, why: 'FIFO gives the ring-by-ring order.' },
    { q: 'BFS gives shortest paths when…', o: ['Edges have different weights', 'All edges have equal weight', 'The graph is a tree only', 'Never'], a: 1, why: 'With weights, use Dijkstra.' },
    { q: 'Time complexity on V nodes and E edges?', o: ['O(V)', 'O(E²)', 'O(V + E)', 'O(V·E)'], a: 2, why: 'Each node and edge is handled once.' },
  ],
  problems: [['Flood fill', 'Easy'], ['Number of islands', 'Medium'], ['Rotting oranges', 'Medium'], ['Shortest path in binary matrix', 'Medium'], ['Word ladder', 'Hard']],
});

add({
  id: 'dfs', name: 'Depth-First Search', cat: 'graph', level: 'Intermediate',
  tc: ['O(V+E)', 'O(V+E)', 'O(V+E)'], sc: 'O(V)',
  short: 'Go as deep as possible, then backtrack (recursion or a stack).',
  idea: 'From a node, pick an unvisited neighbour and go there; keep going deeper. When stuck, return (backtrack) to the previous node and try its next neighbour.',
  analogy: 'Exploring a maze by keeping one hand on the wall and walking back when you hit a dead end.',
  steps: ['Mark the current node visited.', 'For each neighbour: if not visited, DFS into it.', 'When all neighbours are done, return.'],
  when: ['Is there a path? Connected components / islands.', 'Cycle detection.', 'Topological sort.', 'Generating all possibilities (backtracking is DFS on choices).'],
  tips: ['Deep graphs can overflow the recursion stack: use an explicit stack (or raise the limit in Python).', 'Colour states (unvisited/in-progress/done) detect cycles in directed graphs.'],
  mistakes: ['Not marking visited → infinite loop on cycles.', 'Expecting shortest paths from DFS.'],
  code: {
    py: raw`def dfs(graph, u, seen=None, order=None):
    if seen is None: seen, order = set(), []
    seen.add(u); order.append(u)
    for v in graph[u]:
        if v not in seen:
            dfs(graph, v, seen, order)
    return order`,
    cpp: raw`void dfs(const vector<vector<int>>& g, int u, vector<bool>& seen, vector<int>& order) {
    seen[u] = true; order.push_back(u);
    for (int v : g[u])
        if (!seen[v]) dfs(g, v, seen, order);
}`,
    java: raw`static void dfs(List<List<Integer>> g, int u, boolean[] seen, List<Integer> order) {
    seen[u] = true; order.add(u);
    for (int v : g.get(u))
        if (!seen[v]) dfs(g, v, seen, order);
}`,
  },
  real: [
    { t: 'Maze and puzzle solvers', d: 'Try a path, back up at dead ends.' },
    { t: 'Dependency checks', d: 'Detect circular imports in code or circular task dependencies.' },
    { t: 'Paint bucket tool', d: 'Fill all connected pixels of the same colour.' },
  ],
  scenario: { title: 'Explore a cave system', story: 'Caves are connected by tunnels. A robot explores one tunnel as deep as it goes before returning to try another.', input: { labels: { A: '🚪', B: 'C1', C: 'C2', D: 'C3', E: 'C4', F: '💎', G: 'C5' } }, takeaway: '"Explore everything / find any path / all options" → DFS.' },
  quiz: [
    { q: 'DFS can be implemented with recursion or a…', o: ['Queue', 'Stack', 'Heap', 'Hash map'], a: 1, why: 'Recursion itself uses the call stack.' },
    { q: 'Which problem fits DFS best?', o: ['Fewest steps in unweighted graph', 'Count connected components', 'Shortest weighted path', 'Sorting'], a: 1, why: 'Each DFS from an unvisited node covers one component.' },
  ],
  problems: [['Number of islands', 'Medium'], ['Clone graph', 'Medium'], ['Course schedule (cycle detection)', 'Medium'], ['Pacific Atlantic water flow', 'Medium']],
});

add({
  id: 'dijkstra', name: "Dijkstra's Shortest Path", cat: 'graph', level: 'Advanced',
  tc: ['O((V+E) log V)', 'O((V+E) log V)', 'O((V+E) log V)'], sc: 'O(V)',
  short: 'Always finalize the closest unfinished node; relax its edges.',
  idea: 'Keep the best known distance to every node (start = 0, others = ∞). Repeatedly take the unfinished node with the smallest distance: that distance is final. Try to improve ("relax") its neighbours through it. A min-heap gives the smallest quickly.',
  analogy: 'Water poured at the start spreads through pipes; it reaches each junction first by the quickest route.',
  steps: ['dist[start] = 0; push (0, start) into a min-heap.', 'Pop the smallest (d, u). Skip if outdated.', 'For each edge u→v with weight w: if d + w < dist[v], update and push.', 'Repeat until the heap is empty.'],
  when: ['Shortest paths with non-negative weights: roads, network latency, costs.', 'Not for negative weights (use Bellman-Ford).'],
  tips: ['Use "lazy deletion": push duplicates and skip popped entries whose d > dist[u].', 'Store prev[v] to rebuild the actual route.', 'All weights 1 → plain BFS is enough.'],
  mistakes: ['Negative edges: Dijkstra gives wrong answers.', 'Using a plain list instead of a heap → O(V²).'],
  code: {
    py: raw`import heapq

def dijkstra(graph, start):          # graph[u] = [(v, w), ...]
    dist = {u: float('inf') for u in graph}
    dist[start] = 0
    pq = [(0, start)]
    while pq:
        d, u = heapq.heappop(pq)
        if d > dist[u]:
            continue
        for v, w in graph[u]:
            if d + w < dist[v]:
                dist[v] = d + w
                heapq.heappush(pq, (dist[v], v))
    return dist`,
    cpp: raw`vector<long long> dijkstra(const vector<vector<pair<int,int>>>& g, int s) {
    vector<long long> dist(g.size(), LLONG_MAX);
    priority_queue<pair<long long,int>, vector<pair<long long,int>>, greater<>> pq;
    dist[s] = 0; pq.push({0, s});
    while (!pq.empty()) {
        auto [d, u] = pq.top(); pq.pop();
        if (d > dist[u]) continue;
        for (auto [v, w] : g[u])
            if (d + w < dist[v]) { dist[v] = d + w; pq.push({dist[v], v}); }
    }
    return dist;
}`,
    java: raw`static long[] dijkstra(List<List<int[]>> g, int s) {  // int[]{v, w}
    long[] dist = new long[g.size()];
    Arrays.fill(dist, Long.MAX_VALUE); dist[s] = 0;
    PriorityQueue<long[]> pq = new PriorityQueue<>(Comparator.comparingLong(x -> x[0]));
    pq.add(new long[]{0, s});
    while (!pq.isEmpty()) {
        long[] top = pq.poll(); long d = top[0]; int u = (int) top[1];
        if (d > dist[u]) continue;
        for (int[] e : g.get(u))
            if (d + e[1] < dist[e[0]]) { dist[e[0]] = d + e[1]; pq.add(new long[]{dist[e[0]], e[0]}); }
    }
    return dist;
}`,
  },
  real: [
    { t: 'Google Maps / GPS', d: 'Fastest route by travel time (with extra speed-ups like A*).' },
    { t: 'Internet routing', d: 'OSPF routers compute shortest paths with Dijkstra.' },
    { t: 'Delivery apps', d: 'Cheapest route from warehouse to customer.' },
  ],
  scenario: { title: 'Fastest route across the city', story: 'Edge numbers are travel minutes between places. Find the fastest time from Home to every place.', input: { labels: { A: 'Home', B: 'Mall', C: 'Park', D: 'Bank', E: 'Gym', F: 'Office' } }, takeaway: 'Weighted, non-negative → Dijkstra with a min-heap.' },
  quiz: [
    { q: 'Dijkstra fails with…', o: ['Zero-weight edges', 'Negative-weight edges', 'Undirected graphs', 'Cycles'], a: 1, why: 'A later negative edge can improve an already "final" node.' },
    { q: 'Which structure makes picking the closest node fast?', o: ['Queue', 'Stack', 'Min-heap', 'Array'], a: 2, why: 'Pop the minimum in O(log V).' },
    { q: '"Relaxing" an edge u→v means…', o: ['Deleting it', 'Updating dist[v] if going through u is shorter', 'Doubling its weight', 'Marking v done'], a: 1, why: 'dist[v] = min(dist[v], dist[u] + w).' },
  ],
  problems: [['Network delay time', 'Medium'], ['Path with minimum effort', 'Medium'], ['Cheapest flights within K stops', 'Medium'], ['Swim in rising water', 'Hard']],
});

add({
  id: 'topo', name: 'Topological Sort', cat: 'graph', level: 'Advanced',
  tc: ['O(V+E)', 'O(V+E)', 'O(V+E)'], sc: 'O(V)',
  short: 'Order tasks so every prerequisite comes first (Kahn\'s algorithm).',
  idea: 'In a directed graph without cycles (DAG), an arrow A→B means "A before B". Count incoming arrows (in-degree). Nodes with 0 can start. When you finish a node, remove its arrows; new 0 in-degree nodes become ready.',
  analogy: 'Getting dressed: socks before shoes, shirt before tie.',
  steps: ['Compute in-degree of every node.', 'Queue all nodes with in-degree 0.', 'Pop u, append to the order.', 'For each u→v: in-degree[v]--; if 0, queue v.', 'If the order has fewer than V nodes, there is a cycle.'],
  when: ['Course prerequisites.', 'Build systems (compile dependencies first).', 'Spreadsheet formula recalculation.', 'Task scheduling.'],
  tips: ['Also doable with DFS: add a node to the list after visiting all its children, then reverse.', 'Use a min-heap instead of a queue to get the alphabetically smallest order.'],
  mistakes: ['Running it on graphs with cycles and not checking the result size.', 'Arrows in the wrong direction.'],
  code: {
    py: raw`from collections import deque

def topo_sort(n, edges):             # edges: (a, b) means a before b
    g = [[] for _ in range(n)]
    indeg = [0] * n
    for a, b in edges:
        g[a].append(b); indeg[b] += 1
    q = deque(i for i in range(n) if indeg[i] == 0)
    order = []
    while q:
        u = q.popleft(); order.append(u)
        for v in g[u]:
            indeg[v] -= 1
            if indeg[v] == 0:
                q.append(v)
    return order if len(order) == n else None   # None = cycle`,
    cpp: raw`vector<int> topoSort(int n, const vector<pair<int,int>>& edges) {
    vector<vector<int>> g(n); vector<int> indeg(n, 0), order;
    for (auto [a, b] : edges) { g[a].push_back(b); indeg[b]++; }
    queue<int> q;
    for (int i = 0; i < n; i++) if (!indeg[i]) q.push(i);
    while (!q.empty()) {
        int u = q.front(); q.pop(); order.push_back(u);
        for (int v : g[u]) if (--indeg[v] == 0) q.push(v);
    }
    if ((int)order.size() < n) return {};   // cycle
    return order;
}`,
    java: raw`static List<Integer> topoSort(int n, int[][] edges) {
    List<List<Integer>> g = new ArrayList<>();
    for (int i = 0; i < n; i++) g.add(new ArrayList<>());
    int[] indeg = new int[n];
    for (int[] e : edges) { g.get(e[0]).add(e[1]); indeg[e[1]]++; }
    Deque<Integer> q = new ArrayDeque<>();
    for (int i = 0; i < n; i++) if (indeg[i] == 0) q.add(i);
    List<Integer> order = new ArrayList<>();
    while (!q.isEmpty()) {
        int u = q.poll(); order.add(u);
        for (int v : g.get(u)) if (--indeg[v] == 0) q.add(v);
    }
    return order.size() == n ? order : null;  // null = cycle
}`,
  },
  real: [
    { t: 'University course planning', d: 'Take Programming 1 before Data Structures before Algorithms.' },
    { t: 'Package managers and build tools', d: 'npm, Gradle and Make install/build dependencies first.' },
    { t: 'Excel', d: 'Recalculate cells in dependency order.' },
  ],
  scenario: { title: 'Plan your semester courses', story: 'Arrows show prerequisites. Find an order to take all courses.', input: { labels: { A: 'C', B: 'Math', C: 'DS', D: 'DM', E: 'Algo', F: 'AI' } }, takeaway: '"Do X before Y" constraints → topological sort.' },
  quiz: [
    { q: 'Topological sort works only on…', o: ['Undirected graphs', 'Directed acyclic graphs', 'Trees only', 'Weighted graphs'], a: 1, why: 'A cycle means no valid order exists.' },
    { q: 'In Kahn\'s algorithm, which nodes start in the queue?', o: ['In-degree 0', 'Out-degree 0', 'The biggest', 'All'], a: 0, why: 'They have no prerequisites.' },
  ],
  problems: [['Course schedule', 'Medium'], ['Course schedule II', 'Medium'], ['Alien dictionary', 'Hard'], ['Parallel courses', 'Medium']],
});

add({
  id: 'kruskal', name: "Kruskal's MST + Union-Find", cat: 'graph', level: 'Advanced',
  tc: ['O(E log E)', 'O(E log E)', 'O(E log E)'], sc: 'O(V)',
  short: 'Cheapest network connecting all nodes: add cheapest edges that don\'t form loops.',
  idea: 'Sort edges by weight. Go through them cheapest first; add an edge if it connects two different groups. Union-Find (Disjoint Set Union) answers "same group?" almost instantly and merges groups.',
  analogy: 'Connecting villages with roads using the least total road length: build the cheapest useful road first, never build a road between already-connected villages.',
  steps: ['Sort all edges by weight.', 'Each node starts in its own group.', 'For each edge (u, v): if find(u) ≠ find(v), take it and union the groups.', 'Stop after V-1 edges.'],
  when: ['Designing cheapest networks: cables, pipes, roads.', 'Clustering (stop before the last few edges).', 'Union-Find alone: connectivity questions, "number of provinces".'],
  tips: ['Union-Find with path compression + union by rank is nearly O(1) per operation.', 'Prim\'s algorithm is the alternative: grow one tree using a min-heap.'],
  mistakes: ['Forgetting path compression (slow on big inputs).', 'Not stopping at V-1 edges (harmless but wasteful).'],
  code: {
    py: raw`def kruskal(n, edges):                 # edges: (w, u, v)
    parent = list(range(n))
    def find(x):
        while parent[x] != x:
            parent[x] = parent[parent[x]]  # path compression
            x = parent[x]
        return x
    total, mst = 0, []
    for w, u, v in sorted(edges):
        ru, rv = find(u), find(v)
        if ru != rv:
            parent[ru] = rv
            total += w; mst.append((u, v, w))
    return total, mst`,
    cpp: raw`struct DSU {
    vector<int> p;
    DSU(int n) : p(n) { iota(p.begin(), p.end(), 0); }
    int find(int x) { return p[x] == x ? x : p[x] = find(p[x]); }
    bool unite(int a, int b) { a = find(a); b = find(b); if (a == b) return false; p[a] = b; return true; }
};
int kruskal(int n, vector<array<int,3>> edges) {   // {w, u, v}
    sort(edges.begin(), edges.end());
    DSU d(n); int total = 0;
    for (auto [w, u, v] : edges) if (d.unite(u, v)) total += w;
    return total;
}`,
    java: raw`static int[] parent;
static int find(int x) { return parent[x] == x ? x : (parent[x] = find(parent[x])); }

static int kruskal(int n, int[][] edges) {   // {w, u, v}
    parent = new int[n];
    for (int i = 0; i < n; i++) parent[i] = i;
    Arrays.sort(edges, Comparator.comparingInt(e -> e[0]));
    int total = 0;
    for (int[] e : edges) {
        int a = find(e[1]), b = find(e[2]);
        if (a != b) { parent[a] = b; total += e[0]; }
    }
    return total;
}`,
  },
  real: [
    { t: 'Laying fibre-optic cable', d: 'Connect all offices with the least cable.' },
    { t: 'Electric grids and water pipes', d: 'Minimum-cost networks.' },
    { t: 'Image segmentation', d: 'Group similar pixels by merging cheapest differences first.' },
  ],
  scenario: { title: 'Connect village wells with pipes', story: 'Edge numbers are pipe costs (in lakhs). Connect every well with the minimum total cost.', input: { labels: { A: 'W1', B: 'W2', C: 'W3', D: 'W4', E: 'W5', F: 'W6' } }, takeaway: '"Connect everything as cheaply as possible" → MST.' },
  quiz: [
    { q: 'An MST of V nodes has how many edges?', o: ['V', 'V - 1', 'E', '2V'], a: 1, why: 'A tree on V nodes always has V-1 edges.' },
    { q: 'Union-Find is used in Kruskal to…', o: ['Sort edges', 'Check if an edge would form a cycle', 'Find shortest paths', 'Count edges'], a: 1, why: 'Same group already → adding the edge makes a loop.' },
  ],
  problems: [['Number of provinces', 'Medium'], ['Redundant connection', 'Medium'], ['Min cost to connect all points', 'Medium'], ['Accounts merge', 'Medium']],
});

add({
  id: 'nqueens', name: 'Backtracking: N-Queens', cat: 'back', level: 'Advanced',
  tc: ['O(n!)', 'O(n!)', 'O(n!)'], sc: 'O(n)',
  short: 'Try a choice, go deeper, undo it if it leads to a dead end.',
  idea: 'Backtracking builds a solution step by step. At each step, try every option that is still valid; if a later step gets stuck, undo the last choice and try the next one. N-Queens: place one queen per row so no two share a column or diagonal.',
  analogy: 'Solving a Sudoku in pencil: write a guess, and erase it when it causes a contradiction.',
  steps: ['place(row): if row == n, record the solution.', 'For each column: if safe, put a queen.', 'Recurse to row + 1.', 'Remove the queen (backtrack) and try the next column.'],
  when: ['Generate all subsets, permutations, combinations.', 'Puzzles: Sudoku, N-Queens, crosswords.', 'Constraint problems where you must explore choices.'],
  tips: ['Template: choose → explore → un-choose.', 'Prune early: check constraints before recursing.', 'Use sets for used columns and diagonals (r - c and r + c) for O(1) safety checks.'],
  mistakes: ['Forgetting to undo the choice.', 'Copying big state at every step instead of modifying and undoing.'],
  code: {
    py: raw`def solve_n_queens(n):
    cols, d1, d2, board, out = set(), set(), set(), [], []
    def place(r):
        if r == n:
            out.append(board[:]); return
        for c in range(n):
            if c in cols or r - c in d1 or r + c in d2:
                continue
            cols.add(c); d1.add(r - c); d2.add(r + c); board.append(c)
            place(r + 1)
            cols.remove(c); d1.remove(r - c); d2.remove(r + c); board.pop()
    place(0)
    return out`,
    cpp: raw`int n, cnt = 0; vector<bool> col, d1, d2;
void place(int r) {
    if (r == n) { cnt++; return; }
    for (int c = 0; c < n; c++) {
        if (col[c] || d1[r - c + n] || d2[r + c]) continue;
        col[c] = d1[r - c + n] = d2[r + c] = true;
        place(r + 1);
        col[c] = d1[r - c + n] = d2[r + c] = false;   // backtrack
    }
}
// setup: col.assign(n,false); d1.assign(2*n,false); d2.assign(2*n,false); place(0);`,
    java: raw`static int n, count = 0;
static boolean[] col, d1, d2;
static void place(int r) {
    if (r == n) { count++; return; }
    for (int c = 0; c < n; c++) {
        if (col[c] || d1[r - c + n] || d2[r + c]) continue;
        col[c] = d1[r - c + n] = d2[r + c] = true;
        place(r + 1);
        col[c] = d1[r - c + n] = d2[r + c] = false;   // backtrack
    }
}`,
  },
  real: [
    { t: 'Sudoku solvers', d: 'Try a digit, backtrack on conflict.' },
    { t: 'Timetable scheduling', d: 'Assign classes to rooms and slots without clashes.' },
    { t: 'Regex engines', d: 'Try a match path, backtrack if it fails.' },
  ],
  scenario: { title: 'Seat guards so none can see each other', story: 'A museum has a 5×5 grid of rooms. Guards see along rows, columns and diagonals. Place 5 guards so none sees another.', input: { t: 5 }, takeaway: 'Must explore choices with constraints → backtracking with pruning.' },
  quiz: [
    { q: 'The three steps of backtracking are…', o: ['Sort, search, return', 'Choose, explore, un-choose', 'Divide, conquer, merge', 'Push, pop, peek'], a: 1, why: 'Undoing the choice lets you try the next option.' },
    { q: 'Two queens at (r1,c1), (r2,c2) are on the same diagonal if…', o: ['r1 = r2', '|r1 - r2| = |c1 - c2|', 'c1 = c2 + 1', 'r1 + c1 = 0'], a: 1, why: 'Equal row and column distance means same diagonal.' },
  ],
  problems: [['Subsets', 'Medium'], ['Permutations', 'Medium'], ['Combination sum', 'Medium'], ['Word search', 'Medium'], ['N-Queens', 'Hard'], ['Sudoku solver', 'Hard']],
});

add({
  id: 'fib', name: 'DP Basics: Fibonacci', cat: 'dp', level: 'Beginner',
  tc: ['O(n)', 'O(n)', 'O(n)'], sc: 'O(n)',
  short: 'Store answers to small subproblems so you never compute them twice.',
  idea: 'Dynamic Programming = recursion + memory. fib(n) = fib(n-1) + fib(n-2). Plain recursion recomputes fib(3) many times (O(2ⁿ)). Memoization (top-down) caches results; tabulation (bottom-up) fills a table from small to big.',
  analogy: 'Writing answers in a notebook so you never solve the same homework question twice.',
  steps: ['Define the state: dp[i] = answer for size i.', 'Find the recurrence: dp[i] = dp[i-1] + dp[i-2].', 'Set base cases: dp[0] = 0, dp[1] = 1.', 'Fill in order, return dp[n].', 'Optional: keep only the last two values for O(1) memory.'],
  when: ['The problem has overlapping subproblems and optimal substructure.', 'Keywords: "number of ways", "minimum/maximum", "can you reach".'],
  tips: ['5 steps for any DP: state, recurrence, base case, order, answer.', 'Climbing stairs (1 or 2 steps) is exactly Fibonacci.', 'Start with memoized recursion; convert to a table later.'],
  mistakes: ['Forgetting base cases.', 'Filling the table in an order where dependencies aren\'t ready yet.'],
  code: {
    py: raw`from functools import lru_cache

@lru_cache(maxsize=None)         # top-down (memoization)
def fib_memo(n):
    return n if n < 2 else fib_memo(n - 1) + fib_memo(n - 2)

def fib_table(n):                # bottom-up (tabulation), O(1) memory
    a, b = 0, 1
    for _ in range(n):
        a, b = b, a + b
    return a`,
    cpp: raw`long long fib(int n) {
    if (n < 2) return n;
    vector<long long> dp(n + 1);
    dp[0] = 0; dp[1] = 1;
    for (int i = 2; i <= n; i++) dp[i] = dp[i - 1] + dp[i - 2];
    return dp[n];
}`,
    java: raw`static long fib(int n) {
    if (n < 2) return n;
    long[] dp = new long[n + 1];
    dp[1] = 1;
    for (int i = 2; i <= n; i++) dp[i] = dp[i - 1] + dp[i - 2];
    return dp[n];
}`,
  },
  real: [
    { t: 'Counting ways', d: 'Number of ways to climb stairs, tile a floor, or decode a message.' },
    { t: 'Caching in web apps', d: 'Memoization is the same idea as caching expensive API results.' },
    { t: 'Nature and finance models', d: 'Fibonacci growth appears in population and pattern models.' },
  ],
  scenario: { title: 'Ways to climb the stairs', story: 'You can climb 1 or 2 steps at a time. How many ways to reach step 10? ways(n) = ways(n-1) + ways(n-2), which is Fibonacci.', input: { t: 11 }, takeaway: 'Same subproblem used again and again → DP.' },
  quiz: [
    { q: 'Plain recursive Fibonacci runs in…', o: ['O(n)', 'O(n log n)', 'O(2ⁿ) roughly', 'O(1)'], a: 2, why: 'Each call branches into two, recomputing values.' },
    { q: 'Memoization is…', o: ['Bottom-up table filling', 'Caching results of recursive calls', 'Sorting first', 'A greedy choice'], a: 1, why: 'Top-down DP.' },
  ],
  problems: [['Climbing stairs', 'Easy'], ['Fibonacci number', 'Easy'], ['Min cost climbing stairs', 'Easy'], ['House robber', 'Medium'], ['Decode ways', 'Medium']],
});

add({
  id: 'coin', name: 'Coin Change (DP)', cat: 'dp', level: 'Intermediate',
  tc: ['O(A·C)', 'O(A·C)', 'O(A·C)'], sc: 'O(A)',
  short: 'Fewest coins to make an amount: dp[x] = min over coins of dp[x - c] + 1.',
  idea: 'For every amount x from 1 to the target, try every coin c: if you use c last, you need dp[x - c] + 1 coins. Take the minimum. Greedy (largest coin first) can fail: with coins {1, 3, 4} and amount 6, greedy gives 4+1+1 (3 coins) but 3+3 is 2 coins.',
  analogy: 'Building every smaller amount first, then reusing those answers like Lego blocks.',
  steps: ['dp[0] = 0, all others = ∞.', 'For x = 1..amount, for each coin c ≤ x:', 'dp[x] = min(dp[x], dp[x - c] + 1).', 'Answer dp[amount] (∞ → impossible).'],
  when: ['Minimum items to reach a total.', '"Number of ways" variant: dp[x] += dp[x - c] (loop coins outside to avoid counting orders twice).'],
  tips: ['This is "unbounded knapsack": each coin can be reused.', 'Compare with greedy to understand why DP is needed.'],
  mistakes: ['Using greedy for arbitrary coin systems.', 'Returning ∞ instead of -1 when impossible.'],
  code: {
    py: raw`def coin_change(coins, amount):
    INF = float('inf')
    dp = [0] + [INF] * amount
    for x in range(1, amount + 1):
        for c in coins:
            if c <= x and dp[x - c] + 1 < dp[x]:
                dp[x] = dp[x - c] + 1
    return dp[amount] if dp[amount] != INF else -1`,
    cpp: raw`int coinChange(const vector<int>& coins, int amount) {
    vector<int> dp(amount + 1, INT_MAX);
    dp[0] = 0;
    for (int x = 1; x <= amount; x++)
        for (int c : coins)
            if (c <= x && dp[x - c] != INT_MAX) dp[x] = min(dp[x], dp[x - c] + 1);
    return dp[amount] == INT_MAX ? -1 : dp[amount];
}`,
    java: raw`static int coinChange(int[] coins, int amount) {
    int[] dp = new int[amount + 1];
    Arrays.fill(dp, Integer.MAX_VALUE); dp[0] = 0;
    for (int x = 1; x <= amount; x++)
        for (int c : coins)
            if (c <= x && dp[x - c] != Integer.MAX_VALUE) dp[x] = Math.min(dp[x], dp[x - c] + 1);
    return dp[amount] == Integer.MAX_VALUE ? -1 : dp[amount];
}`,
  },
  real: [
    { t: 'Vending and ATM machines', d: 'Give change with the fewest coins/notes.' },
    { t: 'Resource packing', d: 'Fewest standard containers to fill an exact volume.' },
  ],
  scenario: { title: 'A strange country\'s coins', story: 'A country has coins of 1, 5 and 6. Make 10 with the fewest coins. Greedy picks 6+1+1+1+1 (5 coins); DP finds 5+5 (2 coins).', input: { a: [1, 5, 6], t: 10 }, takeaway: 'When greedy can be fooled, DP checks every option once.' },
  quiz: [
    { q: 'Coins {1, 3, 4}, amount 6. Minimum coins?', o: ['3', '2', '4', '6'], a: 1, why: '3 + 3.' },
    { q: 'Recurrence for coin change (minimum)?', o: ['dp[x] = dp[x-1] + 1', 'dp[x] = min(dp[x-c] + 1) over coins c', 'dp[x] = max(dp[x-c])', 'dp[x] = x / max coin'], a: 1, why: 'Try each coin as the last coin.' },
  ],
  problems: [['Coin change', 'Medium'], ['Coin change II (number of ways)', 'Medium'], ['Perfect squares', 'Medium'], ['Minimum cost for tickets', 'Medium']],
});

add({
  id: 'knapsack', name: '0/1 Knapsack', cat: 'dp', level: 'Advanced',
  tc: ['O(n·W)', 'O(n·W)', 'O(n·W)'], sc: 'O(n·W)',
  short: 'Pick items (take or skip each) to maximize value within a weight limit.',
  idea: 'dp[i][w] = best value using the first i items with capacity w. For item i: skip it (dp[i-1][w]) or, if it fits, take it (value + dp[i-1][w - weight]). Take the better.',
  analogy: 'Packing a trip bag with a weight limit: every item is "take it or leave it".',
  steps: ['dp[0][w] = 0 for all w.', 'For each item i and capacity w:', 'If weight > w: dp[i][w] = dp[i-1][w].', 'Else: max(skip, value + dp[i-1][w - weight]).', 'Answer: dp[n][W]. Walk back to find which items were taken.'],
  when: ['Choose a subset under a budget/limit to maximize value.', 'Subset sum / partition equal subset sum (value = weight).', 'Budget allocation, cargo loading.'],
  tips: ['1D trick: loop w from W down to weight so each item is used once.', 'If items can be reused, loop w upward (unbounded knapsack).'],
  mistakes: ['Looping w upward with a 1D array (accidentally reuses items).', 'Greedy by value/weight ratio: only correct for fractional knapsack.'],
  code: {
    py: raw`def knapsack(weights, values, W):
    dp = [0] * (W + 1)                       # 1D version
    for wt, val in zip(weights, values):
        for w in range(W, wt - 1, -1):       # go DOWN: each item once
            dp[w] = max(dp[w], val + dp[w - wt])
    return dp[W]`,
    cpp: raw`int knapsack(const vector<int>& wt, const vector<int>& val, int W) {
    vector<int> dp(W + 1, 0);
    for (size_t i = 0; i < wt.size(); i++)
        for (int w = W; w >= wt[i]; w--)
            dp[w] = max(dp[w], val[i] + dp[w - wt[i]]);
    return dp[W];
}`,
    java: raw`static int knapsack(int[] wt, int[] val, int W) {
    int[] dp = new int[W + 1];
    for (int i = 0; i < wt.length; i++)
        for (int w = W; w >= wt[i]; w--)
            dp[w] = Math.max(dp[w], val[i] + dp[w - wt[i]]);
    return dp[W];
}`,
  },
  real: [
    { t: 'Investment selection', d: 'Choose projects within a budget for the highest return.' },
    { t: 'Cargo and cloud packing', d: 'Load a truck or a server with the most valuable jobs.' },
    { t: 'Exam strategy', d: 'Which questions to attempt in limited time for the most marks.' },
  ],
  scenario: { title: 'Pack for a trek', story: 'Your bag holds 7 kg. Camera (1 kg, value 1), laptop (3 kg, 4), headphones (4 kg, 5), books (5 kg, 7). What gives the most value?', input: { t: 7 }, takeaway: 'Take-or-skip under a limit → 0/1 knapsack DP.' },
  quiz: [
    { q: 'dp[i][w] when item i is too heavy?', o: ['0', 'dp[i-1][w]', 'dp[i][w-1]', 'value[i]'], a: 1, why: 'You can only skip it.' },
    { q: 'In the 1D version, the capacity loop must go…', o: ['Upward', 'Downward', 'Any order', 'Randomly'], a: 1, why: 'Downward makes sure each item is used at most once.' },
  ],
  problems: [['Partition equal subset sum', 'Medium'], ['Target sum', 'Medium'], ['Last stone weight II', 'Medium'], ['Ones and zeroes', 'Medium']],
});

add({
  id: 'lcs', name: 'Longest Common Subsequence', cat: 'dp', level: 'Advanced',
  tc: ['O(n·m)', 'O(n·m)', 'O(n·m)'], sc: 'O(n·m)',
  short: '2D DP on two strings: match → diagonal + 1, else best of up/left.',
  idea: 'dp[i][j] = LCS length of the first i letters of A and first j letters of B. If the letters match, extend the diagonal: dp[i-1][j-1] + 1. Otherwise drop one letter from either string: max(dp[i-1][j], dp[i][j-1]).',
  analogy: 'Comparing two versions of a document to find what stayed the same.',
  steps: ['Row 0 and column 0 are 0 (empty string).', 'For each i, j: match → diagonal + 1; else max(up, left).', 'dp[n][m] is the length.', 'Walk back from the corner to read the letters.'],
  when: ['Diff tools and version control.', 'DNA sequence comparison.', 'Edit distance and many string DPs use the same grid.'],
  tips: ['Draw the grid! String DP is about filling a table.', 'Only two rows are needed if you just want the length.'],
  mistakes: ['Confusing subsequence (gaps allowed) with substring (contiguous).', 'Index shift: dp[i][j] uses A[i-1], B[j-1].'],
  code: {
    py: raw`def lcs(a, b):
    n, m = len(a), len(b)
    dp = [[0] * (m + 1) for _ in range(n + 1)]
    for i in range(1, n + 1):
        for j in range(1, m + 1):
            if a[i - 1] == b[j - 1]:
                dp[i][j] = dp[i - 1][j - 1] + 1
            else:
                dp[i][j] = max(dp[i - 1][j], dp[i][j - 1])
    return dp[n][m]`,
    cpp: raw`int lcs(const string& a, const string& b) {
    int n = a.size(), m = b.size();
    vector<vector<int>> dp(n + 1, vector<int>(m + 1, 0));
    for (int i = 1; i <= n; i++)
        for (int j = 1; j <= m; j++)
            dp[i][j] = a[i - 1] == b[j - 1] ? dp[i - 1][j - 1] + 1
                                            : max(dp[i - 1][j], dp[i][j - 1]);
    return dp[n][m];
}`,
    java: raw`static int lcs(String a, String b) {
    int n = a.length(), m = b.length();
    int[][] dp = new int[n + 1][m + 1];
    for (int i = 1; i <= n; i++)
        for (int j = 1; j <= m; j++)
            dp[i][j] = a.charAt(i - 1) == b.charAt(j - 1) ? dp[i - 1][j - 1] + 1
                                                          : Math.max(dp[i - 1][j], dp[i][j - 1]);
    return dp[n][m];
}`,
  },
  real: [
    { t: 'git diff', d: 'Shows changed lines by finding the longest common subsequence of lines.' },
    { t: 'Bioinformatics', d: 'Compare DNA/protein sequences.' },
    { t: 'Plagiarism detection', d: 'Measure how much two texts share.' },
  ],
  scenario: { title: 'Compare two DNA strands', story: 'How similar are the DNA strands GATTACA and TACGATA? The LCS length measures the shared order of bases.', input: { s: 'GATTACA', s2: 'TACGATA' }, takeaway: 'Two sequences, compare in order → 2D string DP.' },
  quiz: [
    { q: 'LCS of "ABC" and "AC"?', o: ['1', '2 ("AC")', '3', '0'], a: 1, why: 'A and C appear in order in both.' },
    { q: 'When letters differ, dp[i][j] = …', o: ['0', 'dp[i-1][j-1]', 'max(dp[i-1][j], dp[i][j-1])', 'dp[i-1][j-1] + 1'], a: 2, why: 'Skip a letter from one of the strings.' },
  ],
  problems: [['Longest common subsequence', 'Medium'], ['Edit distance', 'Medium'], ['Delete operation for two strings', 'Medium'], ['Shortest common supersequence', 'Hard']],
});

add({
  id: 'activity', name: 'Greedy: Activity Selection', cat: 'greedy', level: 'Intermediate',
  tc: ['O(n log n)', 'O(n log n)', 'O(n log n)'], sc: 'O(1)',
  short: 'Make the best local choice each time: pick the activity that ends first.',
  idea: 'Greedy algorithms make the choice that looks best right now and never look back. For scheduling the most non-overlapping activities, always pick the one that finishes earliest: it leaves the most room for the rest. This is provably optimal here.',
  analogy: 'At a fair with one-at-a-time rides, you pick the ride that ends soonest so you can fit in more rides.',
  steps: ['Sort activities by end time.', 'Pick the first one; last_end = its end.', 'For each next activity: if start ≥ last_end, pick it and update last_end.', 'Otherwise skip it.'],
  when: ['Interval scheduling, meeting rooms.', 'Huffman coding, Dijkstra, Prim/Kruskal are greedy too.', 'Only when you can prove the local choice is safe (otherwise use DP).'],
  tips: ['To use greedy, find a counter-example first; if you can\'t, try to prove it.', 'Interval problems: sort by start or by end; think which one helps.'],
  mistakes: ['Sorting by start time or by duration (both can fail here).', 'Using greedy where DP is needed (coin change with odd coins).'],
  code: {
    py: raw`def max_activities(acts):            # acts: [(start, end), ...]
    acts.sort(key=lambda x: x[1])
    picked, last_end = [], float('-inf')
    for s, e in acts:
        if s >= last_end:
            picked.append((s, e))
            last_end = e
    return picked`,
    cpp: raw`int maxActivities(vector<pair<int,int>> acts) {   // {start, end}
    sort(acts.begin(), acts.end(), [](auto& a, auto& b) { return a.second < b.second; });
    int count = 0, lastEnd = INT_MIN;
    for (auto [s, e] : acts)
        if (s >= lastEnd) { count++; lastEnd = e; }
    return count;
}`,
    java: raw`static int maxActivities(int[][] acts) {   // {start, end}
    Arrays.sort(acts, Comparator.comparingInt(a -> a[1]));
    int count = 0, lastEnd = Integer.MIN_VALUE;
    for (int[] a : acts)
        if (a[0] >= lastEnd) { count++; lastEnd = a[1]; }
    return count;
}`,
  },
  real: [
    { t: 'Meeting room booking', d: 'Fit the most meetings into one room.' },
    { t: 'CPU job scheduling', d: 'Run the most short jobs before a deadline.' },
    { t: 'TV / ad slot planning', d: 'Fit the most ads into a break without overlap.' },
  ],
  scenario: { title: 'Book the auditorium', story: 'Clubs request the auditorium for these time slots (hours). Approve as many as possible without overlaps.', input: { items: [[9, 11], [10, 12], [11, 13], [12, 14], [13, 16], [15, 17], [9, 17]] }, takeaway: 'Max non-overlapping intervals → sort by end, pick greedily.' },
  quiz: [
    { q: 'To maximize the number of activities, sort by…', o: ['Start time', 'End time', 'Duration', 'Name'], a: 1, why: 'Finishing first leaves the most room.' },
    { q: 'Greedy algorithms…', o: ['Try every option', 'Make the locally best choice and never undo it', 'Always need DP tables', 'Use backtracking'], a: 1, why: 'That is what makes them fast, and sometimes wrong.' },
  ],
  problems: [['Non-overlapping intervals', 'Medium'], ['Meeting rooms II', 'Medium'], ['Jump game', 'Medium'], ['Gas station', 'Medium'], ['Minimum number of arrows to burst balloons', 'Medium']],
});
