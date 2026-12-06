/* Lesson content, part 2: array techniques, linear data structures, trees. */
add({
  id: 'twoptr', name: 'Two Pointers', cat: 'array', level: 'Beginner',
  tc: ['O(1)', 'O(n)', 'O(n)'], sc: 'O(1)',
  short: 'Move two indexes toward each other (or together) instead of a nested loop.',
  idea: 'On a sorted array, put one pointer at each end. If the sum is too small, move the left pointer right; if too big, move the right pointer left. Each move rules out one item forever, so the whole thing is O(n) instead of checking every pair (O(n²)).',
  analogy: 'Two friends walking toward each other from opposite ends of a street to meet at the right house.',
  steps: ['Sort the array if it is not sorted.', 'l = 0, r = n - 1.', 'While l < r: compute a[l] + a[r].', 'Equal → answer. Too small → l++. Too big → r--.'],
  when: ['Pair / triplet with a given sum in sorted data.', 'Reversing, palindromes (compare both ends).', 'Removing duplicates in place (slow/fast pointers).', 'Merging two sorted arrays.'],
  tips: ['Pattern hint: "sorted array" + "pair" → two pointers.', 'Slow/fast variant: fast scans, slow writes the kept items.', '3Sum = fix one number + two pointers on the rest.'],
  mistakes: ['Using it on unsorted data for sum problems.', 'Loop condition l <= r when you need two different items.'],
  code: {
    py: raw`def pair_with_sum(a, target):
    a.sort()
    l, r = 0, len(a) - 1
    while l < r:
        s = a[l] + a[r]
        if s == target:
            return a[l], a[r]
        if s < target:
            l += 1
        else:
            r -= 1
    return None`,
    cpp: raw`pair<int,int> pairWithSum(vector<int> a, int target) {
    sort(a.begin(), a.end());
    int l = 0, r = (int)a.size() - 1;
    while (l < r) {
        int s = a[l] + a[r];
        if (s == target) return {a[l], a[r]};
        if (s < target) l++; else r--;
    }
    return {-1, -1};
}`,
    java: raw`static int[] pairWithSum(int[] a, int target) {
    Arrays.sort(a);
    int l = 0, r = a.length - 1;
    while (l < r) {
        int s = a[l] + a[r];
        if (s == target) return new int[]{a[l], a[r]};
        if (s < target) l++; else r--;
    }
    return null;
}`,
  },
  real: [
    { t: 'Budget shopping', d: 'Find two gifts whose prices add up to exactly your budget.' },
    { t: 'Palindrome check', d: 'Compare the first and last characters moving inward.' },
    { t: 'Merging sorted data', d: 'Merging two sorted contact lists.' },
  ],
  scenario: { title: 'Two gifts for exactly ₹1000', story: 'Gift prices (sorted): find two that add up to exactly ₹1000 so you use the whole gift card.', input: { a: [150, 250, 400, 450, 600, 750, 850], t: 1000 }, takeaway: 'Sorted + pair sum → two pointers, O(n).' },
  quiz: [
    { q: 'Sum of a[l] + a[r] is bigger than the target. Which pointer moves?', o: ['l moves right', 'r moves left', 'Both', 'Neither'], a: 1, why: 'We need a smaller sum, so take a smaller right value.' },
    { q: 'Time complexity of the two-pointer pair search (on sorted data)?', o: ['O(n²)', 'O(n)', 'O(log n)', 'O(n³)'], a: 1, why: 'Each step moves one pointer; at most n steps.' },
  ],
  problems: [['Two sum II (sorted input)', 'Medium'], ['Valid palindrome', 'Easy'], ['Remove duplicates from sorted array', 'Easy'], ['3Sum', 'Medium'], ['Container with most water', 'Medium'], ['Trapping rain water', 'Hard']],
});

add({
  id: 'window', name: 'Sliding Window', cat: 'array', level: 'Intermediate',
  tc: ['O(n)', 'O(n)', 'O(n)'], sc: 'O(1)',
  short: 'Keep a window over the array and update it as it slides, instead of recomputing.',
  idea: 'For "subarray / substring of size k" (or "longest/shortest with a condition"), keep the answer for the current window. When the window moves by one, add the new item and remove the old one, an O(1) update.',
  analogy: 'A train window: as the train moves, one new tree comes into view and one leaves. You don\'t re-look at the whole view.',
  steps: ['Compute the first window (first k items).', 'Slide: add a[r], remove a[r - k].', 'Update the best answer.', 'Variable window: grow the right end; shrink the left end while the condition is broken.'],
  when: ['"Maximum/minimum sum of k consecutive items."', '"Longest substring without repeating characters."', '"Smallest subarray with sum ≥ S."'],
  tips: ['Pattern hint: "contiguous" + "subarray/substring" → sliding window.', 'Use a hash map in the window to track counts of characters.'],
  mistakes: ['Recomputing the whole window sum each time (O(n·k)).', 'Forgetting to shrink the left side in variable windows.'],
  code: {
    py: raw`def max_sum_window(a, k):
    s = best = sum(a[:k])
    for r in range(k, len(a)):
        s += a[r] - a[r - k]
        best = max(best, s)
    return best`,
    cpp: raw`int maxSumWindow(const vector<int>& a, int k) {
    int s = 0;
    for (int i = 0; i < k; i++) s += a[i];
    int best = s;
    for (int r = k; r < (int)a.size(); r++) {
        s += a[r] - a[r - k];
        best = max(best, s);
    }
    return best;
}`,
    java: raw`static int maxSumWindow(int[] a, int k) {
    int s = 0;
    for (int i = 0; i < k; i++) s += a[i];
    int best = s;
    for (int r = k; r < a.length; r++) {
        s += a[r] - a[r - k];
        best = Math.max(best, s);
    }
    return best;
}`,
  },
  real: [
    { t: 'Moving averages', d: 'Stock charts show a 7-day moving average updated each day.' },
    { t: 'Network rate limiting', d: '"At most 100 requests in any 60-second window."' },
    { t: 'Best week of sales', d: 'Find the 7 consecutive days with the most sales.' },
  ],
  scenario: { title: 'Best 3-day sales streak', story: 'Daily sales of a shop for 9 days. The owner wants the best 3 days in a row to plan a festival offer.', input: { a: [12, 7, 15, 20, 9, 30, 25, 11, 8], t: 3 }, takeaway: 'Contiguous range + fixed size → slide, don\'t recompute.' },
  quiz: [
    { q: 'Sliding the window right by one, the sum changes by…', o: ['Recomputing all k items', 'Adding the new item and subtracting the item that left', 'Doubling', 'Nothing'], a: 1, why: 'That\'s the O(1) update that makes it O(n).' },
    { q: 'Which keyword hints at a sliding window?', o: ['"Subsequence"', '"Contiguous subarray"', '"Any pair"', '"Tree"'], a: 1, why: 'Windows are contiguous ranges.' },
  ],
  problems: [['Maximum average subarray I', 'Easy'], ['Longest substring without repeating characters', 'Medium'], ['Minimum size subarray sum', 'Medium'], ['Permutation in string', 'Medium'], ['Sliding window maximum', 'Hard']],
});

add({
  id: 'prefix', name: 'Prefix Sum', cat: 'array', level: 'Beginner',
  tc: ['O(n)', 'O(n)', 'O(n)'], sc: 'O(n)',
  short: 'Precompute running totals so any range sum is one subtraction.',
  idea: 'pre[i] = sum of the first i items. Then the sum of a[l..r] = pre[r+1] - pre[l]. Build once in O(n), answer every range question in O(1).',
  analogy: 'Car odometer: distance between two cities = reading at the second city minus reading at the first.',
  steps: ['pre[0] = 0.', 'pre[i+1] = pre[i] + a[i].', 'sum(l..r) = pre[r+1] - pre[l].'],
  when: ['Many range-sum questions on data that doesn\'t change.', '"Subarray sum equals K" (prefix sum + hash map).', '2D version for sums of rectangles in a grid.'],
  tips: ['Use size n+1 with pre[0] = 0 to avoid special cases.', 'Count subarrays with sum K: store how often each prefix sum appeared.'],
  mistakes: ['Off-by-one: mixing pre[r] and pre[r+1].', 'Integer overflow on big sums (use long).'],
  code: {
    py: raw`def build_prefix(a):
    pre = [0]
    for x in a:
        pre.append(pre[-1] + x)
    return pre

def range_sum(pre, l, r):   # inclusive l..r
    return pre[r + 1] - pre[l]`,
    cpp: raw`vector<long long> buildPrefix(const vector<int>& a) {
    vector<long long> pre(a.size() + 1, 0);
    for (size_t i = 0; i < a.size(); i++) pre[i + 1] = pre[i] + a[i];
    return pre;
}
long long rangeSum(const vector<long long>& pre, int l, int r) {
    return pre[r + 1] - pre[l];
}`,
    java: raw`static long[] buildPrefix(int[] a) {
    long[] pre = new long[a.length + 1];
    for (int i = 0; i < a.length; i++) pre[i + 1] = pre[i] + a[i];
    return pre;
}
static long rangeSum(long[] pre, int l, int r) {
    return pre[r + 1] - pre[l];
}`,
  },
  real: [
    { t: 'Bank statements', d: 'Running balance: money spent between two dates is a subtraction.' },
    { t: 'Image processing', d: '2D prefix sums (integral images) blur and detect faces fast.' },
    { t: 'Analytics dashboards', d: 'Total visitors between any two days, instantly.' },
  ],
  scenario: { title: 'Steps walked between two days', story: 'Your fitness band stores daily steps (in thousands). Answer "how many steps from Tuesday to Friday?" instantly.', input: { a: [6, 8, 5, 10, 7, 12, 4] }, takeaway: 'Many range queries on fixed data → build prefix sums once.' },
  quiz: [
    { q: 'With pre[0] = 0, the sum of a[2..5] is…', o: ['pre[5] - pre[2]', 'pre[6] - pre[2]', 'pre[6] - pre[3]', 'pre[5] - pre[1]'], a: 1, why: 'sum(l..r) = pre[r+1] - pre[l].' },
    { q: 'Time to answer one range sum after building?', o: ['O(1)', 'O(log n)', 'O(n)', 'O(n²)'], a: 0, why: 'One subtraction.' },
  ],
  problems: [['Range sum query (immutable)', 'Easy'], ['Running sum of 1D array', 'Easy'], ['Subarray sum equals K', 'Medium'], ['Product of array except self', 'Medium']],
});

add({
  id: 'kadane', name: "Kadane's Algorithm", cat: 'array', level: 'Intermediate',
  tc: ['O(n)', 'O(n)', 'O(n)'], sc: 'O(1)',
  short: 'Largest-sum contiguous subarray in one pass: extend or restart.',
  idea: 'Walk through the array keeping cur = best sum of a subarray ending here. At each item x: either extend the previous run (cur + x) or start a new run at x, whichever is bigger. Track the best cur ever seen.',
  analogy: 'A business tracks its running profit. If the running total goes negative, it is better to "start fresh" from today than to carry the loss.',
  steps: ['cur = 0, best = -∞.', 'For each x: cur = max(x, cur + x).', 'best = max(best, cur).', 'Return best.'],
  when: ['"Maximum subarray sum."', 'Best time to buy/sell stock (on daily price changes).', 'It\'s a tiny DP: the state is "best ending here".'],
  tips: ['Starting with best = -∞ (not 0) handles all-negative arrays.', 'To return the range, remember the index where the current run started.'],
  mistakes: ['Initializing best = 0 → wrong for all-negative input.', 'Confusing subarray (contiguous) with subsequence.'],
  code: {
    py: raw`def max_subarray(a):
    cur, best = 0, float('-inf')
    for x in a:
        cur = max(x, cur + x)
        best = max(best, cur)
    return best`,
    cpp: raw`long long maxSubarray(const vector<int>& a) {
    long long cur = 0, best = LLONG_MIN;
    for (int x : a) {
        cur = max((long long)x, cur + x);
        best = max(best, cur);
    }
    return best;
}`,
    java: raw`static long maxSubarray(int[] a) {
    long cur = 0, best = Long.MIN_VALUE;
    for (int x : a) {
        cur = Math.max(x, cur + x);
        best = Math.max(best, cur);
    }
    return best;
}`,
  },
  real: [
    { t: 'Stock trading', d: 'Find the best period to hold a stock from daily price changes.' },
    { t: 'Business analytics', d: 'Most profitable stretch of consecutive months.' },
    { t: 'Signal processing', d: 'Find the strongest burst in a noisy signal.' },
  ],
  scenario: { title: 'Most profitable stretch of a shop', story: 'Daily profit/loss (in ₹ thousands) for 9 days. Which consecutive days made the most money?', input: { a: [3, -5, 4, 2, -1, 6, -7, 2, 1] }, takeaway: '"Best contiguous range" with positives and negatives → Kadane, O(n).' },
  quiz: [
    { q: 'At each step Kadane sets cur to…', o: ['cur + x always', 'max(x, cur + x)', 'max(cur, x)', 'x'], a: 1, why: 'Either extend the run or restart at x.' },
    { q: 'All numbers are negative. What is the answer?', o: ['0', 'The largest (least negative) number', 'Sum of all', '-∞'], a: 1, why: 'The best subarray is the single largest item.' },
  ],
  problems: [['Maximum subarray', 'Medium'], ['Best time to buy and sell stock', 'Easy'], ['Maximum product subarray', 'Medium'], ['Maximum sum circular subarray', 'Medium']],
});

add({
  id: 'stack', name: 'Stack', cat: 'linear', level: 'Beginner',
  tc: ['O(1)', 'O(1)', 'O(1)'], sc: 'O(n)',
  short: 'Last In, First Out: push on top, pop from the top.',
  idea: 'A stack only lets you touch the top item: push adds on top, pop removes from the top. It is perfect whenever the most recent thing must be handled first, like matching brackets.',
  analogy: 'A stack of plates: you take the plate you put last.',
  steps: ['push(x): put x on top.', 'pop(): remove and return the top.', 'peek(): look at the top without removing.', 'Brackets: push openers; on a closer, the top must be its matching opener.'],
  when: ['Undo/redo, browser back button.', 'Matching brackets, evaluating expressions.', 'DFS without recursion.', '"Next greater element" (monotonic stack).'],
  tips: ['Python: list with append/pop. C++: std::stack. Java: ArrayDeque (faster than Stack).', 'Recursion uses the call stack: any recursion can be rewritten with an explicit stack.'],
  mistakes: ['Popping from an empty stack (check first).', 'Forgetting to check the stack is empty at the end (unclosed brackets).'],
  code: {
    py: raw`def is_balanced(s):
    pair = {')': '(', ']': '[', '}': '{'}
    st = []
    for ch in s:
        if ch in '([{':
            st.append(ch)
        elif ch in pair:
            if not st or st[-1] != pair[ch]:
                return False
            st.pop()
    return not st`,
    cpp: raw`bool isBalanced(const string& s) {
    stack<char> st;
    for (char ch : s) {
        if (ch == '(' || ch == '[' || ch == '{') st.push(ch);
        else {
            char need = ch == ')' ? '(' : ch == ']' ? '[' : '{';
            if (st.empty() || st.top() != need) return false;
            st.pop();
        }
    }
    return st.empty();
}`,
    java: raw`static boolean isBalanced(String s) {
    Deque<Character> st = new ArrayDeque<>();
    for (char ch : s.toCharArray()) {
        if ("([{".indexOf(ch) >= 0) st.push(ch);
        else {
            char need = ch == ')' ? '(' : ch == ']' ? '[' : '{';
            if (st.isEmpty() || st.pop() != need) return false;
        }
    }
    return st.isEmpty();
}`,
  },
  real: [
    { t: 'Undo in editors', d: 'Every action is pushed; Ctrl+Z pops the latest.' },
    { t: 'Browser back button', d: 'Visited pages are a stack.' },
    { t: 'Code editors and compilers', d: 'Check matching brackets and parse expressions.' },
    { t: 'Function calls', d: 'Every program runs on a call stack.' },
  ],
  scenario: { title: 'Code editor bracket checker', story: 'You are building a code editor. Underline the code in red when brackets don\'t match. Try: {[(])}', input: { s: '{[(])}' }, takeaway: 'Most recent must be handled first → stack.' },
  quiz: [
    { q: 'Stack order is…', o: ['FIFO', 'LIFO', 'Sorted', 'Random'], a: 1, why: 'Last in, first out.' },
    { q: 'Which uses a stack?', o: ['Printer jobs in order', 'Undo button', 'Ticket counter line', 'Round-robin CPU scheduling'], a: 1, why: 'Undo reverses the most recent action first.' },
    { q: 'Is "([)]" balanced?', o: ['Yes', 'No'], a: 1, why: '")" arrives while "[" is on top.' },
  ],
  problems: [['Valid parentheses', 'Easy'], ['Min stack', 'Medium'], ['Evaluate reverse Polish notation', 'Medium'], ['Daily temperatures (monotonic stack)', 'Medium'], ['Largest rectangle in histogram', 'Hard']],
});

add({
  id: 'queue', name: 'Queue', cat: 'linear', level: 'Beginner',
  tc: ['O(1)', 'O(1)', 'O(1)'], sc: 'O(n)',
  short: 'First In, First Out: join at the rear, leave from the front.',
  idea: 'A queue serves items in the order they arrived. Enqueue adds at the rear, dequeue removes from the front. A deque (double-ended queue) allows both ends.',
  analogy: 'A line at a ticket counter: the first person in line is served first.',
  steps: ['enqueue(x): add at the rear.', 'dequeue(): remove from the front.', 'peek(): look at the front.', 'isEmpty(): check before dequeue.'],
  when: ['Processing tasks in arrival order (printer, messages).', 'BFS on graphs and trees.', 'Buffers (keyboard input, video streaming).'],
  tips: ['Python: collections.deque (list.pop(0) is O(n)!). C++: std::queue / deque. Java: ArrayDeque.', 'A circular array implements a fixed-size queue without shifting.'],
  mistakes: ['Using a Python list and pop(0): slow.', 'Dequeuing from an empty queue.'],
  code: {
    py: raw`from collections import deque

q = deque()
q.append('Asha')      # enqueue
q.append('Ben')
front = q[0]          # peek
first = q.popleft()   # dequeue -> 'Asha'`,
    cpp: raw`#include <queue>
queue<string> q;
q.push("Asha");           // enqueue
q.push("Ben");
string front = q.front(); // peek
q.pop();                  // dequeue`,
    java: raw`Deque<String> q = new ArrayDeque<>();
q.offer("Asha");          // enqueue
q.offer("Ben");
String front = q.peek();  // peek
String first = q.poll();  // dequeue -> "Asha"`,
  },
  real: [
    { t: 'Printer queue', d: 'Documents print in the order they were sent.' },
    { t: 'Customer support chat', d: 'Customers are connected in arrival order.' },
    { t: 'Message queues', d: 'Kafka and RabbitMQ deliver events in order between services.' },
    { t: 'BFS', d: 'Shortest paths in unweighted graphs use a queue.' },
  ],
  scenario: { title: 'Bank token system', story: 'Customers take tokens and are called in order. Watch people join and get served.', input: {}, takeaway: 'Fairness by arrival order → queue.' },
  quiz: [
    { q: 'Queue order is…', o: ['LIFO', 'FIFO', 'Priority', 'Random'], a: 1, why: 'First in, first out.' },
    { q: 'In Python, which is the right queue?', o: ['list.pop(0)', 'collections.deque', 'set', 'dict'], a: 1, why: 'deque.popleft() is O(1); list.pop(0) is O(n).' },
  ],
  problems: [['Implement queue using stacks', 'Easy'], ['Number of recent calls', 'Easy'], ['Design circular queue', 'Medium'], ['Rotting oranges (BFS)', 'Medium']],
});

add({
  id: 'linkedlist', name: 'Linked List (Reverse)', cat: 'linear', level: 'Beginner',
  tc: ['O(n)', 'O(n)', 'O(n)'], sc: 'O(1)',
  short: 'Nodes connected by pointers; reversing flips every arrow.',
  idea: 'A linked list is a chain of nodes; each node stores a value and a pointer to the next node. Insert/delete at a known spot is O(1), but reaching the k-th node is O(k). Reversing uses three pointers: prev, cur and next.',
  analogy: 'A treasure hunt: each clue tells you where the next clue is.',
  steps: ['prev = null, cur = head.', 'Save next = cur.next.', 'Flip: cur.next = prev.', 'Move: prev = cur, cur = next.', 'At the end, prev is the new head.'],
  when: ['Lots of insertions/deletions in the middle.', 'Implementing stacks, queues, LRU caches (with a hash map).', 'Interview favourite: reversing, cycle detection, merging.'],
  tips: ['Draw boxes and arrows on paper: every list problem becomes easier.', 'Use a dummy head node to avoid special cases at the start.', 'Fast & slow pointers find the middle and detect cycles.'],
  mistakes: ['Losing the rest of the list by flipping before saving next.', 'Forgetting to update head.', 'Null pointer errors on empty lists.'],
  code: {
    py: raw`class Node:
    def __init__(self, val, nxt=None):
        self.val, self.next = val, nxt

def reverse(head):
    prev, cur = None, head
    while cur:
        nxt = cur.next
        cur.next = prev
        prev, cur = cur, nxt
    return prev`,
    cpp: raw`struct Node { int val; Node* next; };

Node* reverse(Node* head) {
    Node *prev = nullptr, *cur = head;
    while (cur) {
        Node* nxt = cur->next;
        cur->next = prev;
        prev = cur; cur = nxt;
    }
    return prev;
}`,
    java: raw`class Node { int val; Node next; Node(int v) { val = v; } }

static Node reverse(Node head) {
    Node prev = null, cur = head;
    while (cur != null) {
        Node nxt = cur.next;
        cur.next = prev;
        prev = cur; cur = nxt;
    }
    return prev;
}`,
  },
  real: [
    { t: 'Music playlists', d: 'Next/previous song (doubly linked list).' },
    { t: 'LRU cache', d: 'Browsers and databases keep recently used items in a linked list + hash map.' },
    { t: 'Memory allocators', d: 'Free memory blocks are kept in a linked "free list".' },
  ],
  scenario: { title: 'Reverse a playlist', story: 'Your road-trip playlist is a linked list of songs 1→2→3→4. Play it backwards for the ride home.', input: { a: [1, 2, 3, 4] }, takeaway: 'Pointer problems: save next, flip, move.' },
  quiz: [
    { q: 'Accessing the k-th element of a linked list costs…', o: ['O(1)', 'O(k)', 'O(log k)', 'O(k²)'], a: 1, why: 'You must follow k pointers.' },
    { q: 'In the reverse loop, what must you do first?', o: ['cur.next = prev', 'Save next = cur.next', 'prev = cur', 'Return prev'], a: 1, why: 'Otherwise you lose the rest of the list.' },
  ],
  problems: [['Reverse linked list', 'Easy'], ['Merge two sorted lists', 'Easy'], ['Linked list cycle', 'Easy'], ['Middle of the linked list', 'Easy'], ['LRU cache', 'Medium']],
});

add({
  id: 'hash', name: 'Hash Table', cat: 'linear', level: 'Beginner',
  tc: ['O(1)', 'O(1)', 'O(n)'], sc: 'O(n)',
  short: 'A hash function turns a key into a bucket number for O(1) lookups.',
  idea: 'A hash function maps a key to an index (here key % size). Store the key in that bucket. To find it, compute the same index and look only there. Two keys in one bucket is a collision; chaining keeps a small list in each bucket.',
  analogy: 'A library where the book\'s first letter tells you which shelf to go to directly.',
  steps: ['index = hash(key) % size.', 'Insert: add the key to bucket[index].', 'Search: look only in bucket[index].', 'If buckets get too full, double the size and re-insert (rehash).'],
  when: ['"Have I seen this before?" (duplicates).', 'Counting frequencies.', 'Two Sum in O(n).', 'Caching results.'],
  tips: ['Python: dict / set. C++: unordered_map / unordered_set. Java: HashMap / HashSet.', 'Pattern hint: nested loop looking for a match → replace inner loop with a hash lookup.'],
  mistakes: ['Assuming hash maps keep order (use sorted structures if you need order).', 'Using mutable objects (lists) as keys in Python.'],
  code: {
    py: raw`def two_sum(nums, target):
    seen = {}                      # value -> index
    for i, x in enumerate(nums):
        if target - x in seen:
            return seen[target - x], i
        seen[x] = i
    return None`,
    cpp: raw`vector<int> twoSum(const vector<int>& nums, int target) {
    unordered_map<int, int> seen;  // value -> index
    for (int i = 0; i < (int)nums.size(); i++) {
        auto it = seen.find(target - nums[i]);
        if (it != seen.end()) return {it->second, i};
        seen[nums[i]] = i;
    }
    return {};
}`,
    java: raw`static int[] twoSum(int[] nums, int target) {
    Map<Integer, Integer> seen = new HashMap<>(); // value -> index
    for (int i = 0; i < nums.length; i++) {
        Integer j = seen.get(target - nums[i]);
        if (j != null) return new int[]{j, i};
        seen.put(nums[i], i);
    }
    return null;
}`,
  },
  real: [
    { t: 'Login systems', d: 'Find a user by username instantly.' },
    { t: 'Caches', d: 'Redis and browser caches map URLs to saved responses.' },
    { t: 'Compilers', d: 'Symbol tables map variable names to their info.' },
    { t: 'Spell checkers', d: 'Is this word in the dictionary? One lookup.' },
  ],
  scenario: { title: 'Find a ticket by PNR', story: 'A railway system stores bookings by PNR number. Look up PNR 22 without scanning every booking.', input: { a: [15, 11, 27, 8, 12, 22, 33, 41], t: 22 }, takeaway: 'Lookup by key → hash map, O(1) on average.' },
  quiz: [
    { q: 'Average lookup time in a hash table?', o: ['O(1)', 'O(log n)', 'O(n)', 'O(n log n)'], a: 0, why: 'Compute the bucket, check a tiny chain.' },
    { q: 'Two keys land in the same bucket. This is called…', o: ['Overflow', 'Collision', 'Rotation', 'Recursion'], a: 1, why: 'Handled by chaining or open addressing.' },
    { q: 'Two Sum with a hash map takes…', o: ['O(n²)', 'O(n)', 'O(log n)', 'O(1)'], a: 1, why: 'One pass with O(1) lookups.' },
  ],
  problems: [['Two sum', 'Easy'], ['Contains duplicate', 'Easy'], ['Valid anagram', 'Easy'], ['Group anagrams', 'Medium'], ['Longest consecutive sequence', 'Medium']],
});

add({
  id: 'bst', name: 'Binary Search Tree', cat: 'tree', level: 'Intermediate',
  tc: ['O(log n)', 'O(log n)', 'O(n)'], sc: 'O(n)',
  short: 'Left is smaller, right is bigger: search, insert and delete by going down one path.',
  idea: 'Each node has at most two children. Everything in the left subtree is smaller than the node, everything in the right subtree is bigger. To find or insert a value, start at the root and go left or right. That is binary search on a tree.',
  analogy: 'A "20 questions" game: each answer (smaller/bigger) sends you down one branch.',
  steps: ['Start at the root.', 'If the value equals the node: found.', 'If smaller: go left. If bigger: go right.', 'Insert: when you reach an empty spot, create the node there.'],
  when: ['Sorted data that changes often (insert/delete).', 'Range queries: all values between 20 and 50.', 'Finding floor/ceiling (closest smaller/bigger).'],
  tips: ['In-order traversal of a BST gives sorted order.', 'Balanced trees (AVL, Red-Black) keep the height at log n. C++ std::map and Java TreeMap are Red-Black trees.', 'Inserting sorted data into a plain BST makes it a "linked list" (O(n)).'],
  mistakes: ['Checking only the direct children when validating a BST (must check the whole subtree range).', 'Forgetting duplicates policy.'],
  code: {
    py: raw`class Node:
    def __init__(self, v):
        self.v, self.left, self.right = v, None, None

def insert(root, v):
    if not root:
        return Node(v)
    if v < root.v:
        root.left = insert(root.left, v)
    elif v > root.v:
        root.right = insert(root.right, v)
    return root

def search(root, v):
    while root and root.v != v:
        root = root.left if v < root.v else root.right
    return root`,
    cpp: raw`struct Node { int v; Node *left = nullptr, *right = nullptr; Node(int x) : v(x) {} };

Node* insert(Node* root, int v) {
    if (!root) return new Node(v);
    if (v < root->v) root->left = insert(root->left, v);
    else if (v > root->v) root->right = insert(root->right, v);
    return root;
}
Node* search(Node* root, int v) {
    while (root && root->v != v) root = v < root->v ? root->left : root->right;
    return root;
}`,
    java: raw`class Node { int v; Node left, right; Node(int x) { v = x; } }

static Node insert(Node root, int v) {
    if (root == null) return new Node(v);
    if (v < root.v) root.left = insert(root.left, v);
    else if (v > root.v) root.right = insert(root.right, v);
    return root;
}
static Node search(Node root, int v) {
    while (root != null && root.v != v) root = v < root.v ? root.left : root.right;
    return root;
}`,
  },
  real: [
    { t: 'Ordered maps', d: 'std::map / TreeMap keep keys sorted with O(log n) operations.' },
    { t: 'Database indexes', d: 'B-trees (a wider cousin of BSTs) index almost every database.' },
    { t: 'Auto-complete and ranges', d: 'Find all prices between ₹500 and ₹1000.' },
  ],
  scenario: { title: 'Price index for an online store', story: 'Product prices are inserted as they are added. Then a customer looks for the product priced 45.', input: { a: [50, 30, 70, 20, 45, 60, 80, 65], t: 45 }, takeaway: 'Dynamic sorted data → BST (balanced in practice).' },
  quiz: [
    { q: 'Which traversal of a BST gives sorted output?', o: ['Pre-order', 'In-order', 'Post-order', 'Level-order'], a: 1, why: 'Left subtree (smaller), node, right subtree (bigger).' },
    { q: 'Worst-case search in an unbalanced BST?', o: ['O(1)', 'O(log n)', 'O(n)', 'O(n²)'], a: 2, why: 'Inserting sorted data makes a chain of height n.' },
  ],
  problems: [['Search in a BST', 'Easy'], ['Insert into a BST', 'Medium'], ['Validate binary search tree', 'Medium'], ['Kth smallest element in a BST', 'Medium'], ['Lowest common ancestor of a BST', 'Medium']],
});

add({
  id: 'traversal', name: 'Tree Traversals', cat: 'tree', level: 'Beginner',
  tc: ['O(n)', 'O(n)', 'O(n)'], sc: 'O(h)',
  short: 'In-order, pre-order, post-order (DFS) and level-order (BFS).',
  idea: 'Visiting every node of a tree in a fixed order. DFS orders differ only in when you visit the node relative to its children: pre (before), in (between), post (after). Level-order visits row by row with a queue.',
  analogy: 'Reading a family tree: by generation (level-order), or following one family line to the end first (DFS).',
  steps: ['Pre-order: node, left, right.', 'In-order: left, node, right.', 'Post-order: left, right, node.', 'Level-order: queue the root; pop, visit, push children.'],
  when: ['Pre-order: copy/serialize a tree.', 'In-order: sorted output of a BST.', 'Post-order: delete a tree, compute heights/sizes (children first).', 'Level-order: shortest path in a tree, print by levels.'],
  tips: ['Most tree problems are "do something at each node + combine children\'s answers" (post-order).', 'h = tree height: recursion uses O(h) stack.'],
  mistakes: ['Forgetting the base case (null node).', 'Mixing up the three DFS orders: remember where "node" sits.'],
  code: {
    py: raw`def inorder(n, out):
    if n:
        inorder(n.left, out); out.append(n.v); inorder(n.right, out)

def preorder(n, out):
    if n:
        out.append(n.v); preorder(n.left, out); preorder(n.right, out)

def postorder(n, out):
    if n:
        postorder(n.left, out); postorder(n.right, out); out.append(n.v)

from collections import deque
def level_order(root):
    out, q = [], deque([root] if root else [])
    while q:
        n = q.popleft(); out.append(n.v)
        if n.left: q.append(n.left)
        if n.right: q.append(n.right)
    return out`,
    cpp: raw`void inorder(Node* n, vector<int>& out) {
    if (!n) return;
    inorder(n->left, out); out.push_back(n->v); inorder(n->right, out);
}
vector<int> levelOrder(Node* root) {
    vector<int> out; queue<Node*> q;
    if (root) q.push(root);
    while (!q.empty()) {
        Node* n = q.front(); q.pop(); out.push_back(n->v);
        if (n->left) q.push(n->left);
        if (n->right) q.push(n->right);
    }
    return out;
}`,
    java: raw`static void inorder(Node n, List<Integer> out) {
    if (n == null) return;
    inorder(n.left, out); out.add(n.v); inorder(n.right, out);
}
static List<Integer> levelOrder(Node root) {
    List<Integer> out = new ArrayList<>();
    Deque<Node> q = new ArrayDeque<>();
    if (root != null) q.add(root);
    while (!q.isEmpty()) {
        Node n = q.poll(); out.add(n.v);
        if (n.left != null) q.add(n.left);
        if (n.right != null) q.add(n.right);
    }
    return out;
}`,
  },
  real: [
    { t: 'File explorers', d: 'Folder size = post-order (sum children first).' },
    { t: 'HTML DOM', d: 'Browsers walk the page tree to render and search elements.' },
    { t: 'Compilers', d: 'Expression trees are evaluated in post-order.' },
    { t: 'Org charts', d: 'Print by level: CEO, then managers, then teams.' },
  ],
  scenario: { title: 'Company org chart', story: 'Employee IDs are arranged in a reporting tree. HR wants lists in different orders: by level for the newsletter, sorted by ID for payroll.', input: { a: [40, 20, 60, 10, 30, 50, 70] }, takeaway: 'Pick the order that matches the job: sorted (in), copy (pre), children-first (post), by level (BFS).' },
  quiz: [
    { q: 'To compute the size of every folder, which order?', o: ['Pre-order', 'In-order', 'Post-order', 'Random'], a: 2, why: 'You need the children\'s sizes before the parent\'s.' },
    { q: 'Level-order traversal uses a…', o: ['Stack', 'Queue', 'Heap', 'Hash map'], a: 1, why: 'FIFO processes nodes level by level.' },
  ],
  problems: [['Binary tree inorder traversal', 'Easy'], ['Maximum depth of binary tree', 'Easy'], ['Binary tree level order traversal', 'Medium'], ['Serialize and deserialize binary tree', 'Hard']],
});
