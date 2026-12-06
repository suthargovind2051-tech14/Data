/* Lesson content, part 1: searching and sorting.
   Each lesson: idea, analogy, steps, when to use, tips, mistakes, code (3 languages),
   real-world uses, a training scenario (re-runs the animation on real-life data),
   quiz and practice problems. */
const ALGOS = [];
const CATS = [
  { id: 'search', name: 'Searching', icon: '🔍' },
  { id: 'sort', name: 'Sorting', icon: '📊' },
  { id: 'array', name: 'Array Techniques', icon: '🧮' },
  { id: 'linear', name: 'Stack, Queue, List, Hash', icon: '📦' },
  { id: 'tree', name: 'Trees', icon: '🌳' },
  { id: 'graph', name: 'Graphs', icon: '🕸️' },
  { id: 'back', name: 'Backtracking', icon: '♛' },
  { id: 'dp', name: 'Dynamic Programming', icon: '🧩' },
  { id: 'greedy', name: 'Greedy', icon: '🪙' },
];
const add = o => ALGOS.push(o);
const raw = String.raw;

add({
  id: 'linear', name: 'Linear Search', cat: 'search', level: 'Beginner',
  tc: ['O(1)', 'O(n)', 'O(n)'], sc: 'O(1)',
  short: 'Check every item one by one until you find the target.',
  idea: 'Start at the first item and compare each item with the target. Stop when you find it, or when the list ends.',
  analogy: 'Looking for your friend in a queue by checking every face from the front to the back.',
  steps: ['Start at index 0.', 'Compare the item with the target.', 'If equal, return the index.', 'Otherwise move to the next item.', 'If you reach the end, return -1 (not found).'],
  when: ['The list is small or unsorted.', 'You search only once (sorting first would cost more).', 'Data comes as a stream you can only read once.'],
  tips: ['Always the first idea: write it, then ask "can I do better?"', 'If you search the same list many times, sort it once and use binary search, or use a hash set.'],
  mistakes: ['Returning -1 inside the loop on the first mismatch (return only after the loop).', 'Off-by-one: looping to i <= n reads past the end.'],
  code: {
    py: raw`def linear_search(a, target):
    for i, x in enumerate(a):
        if x == target:
            return i
    return -1`,
    cpp: raw`int linearSearch(const vector<int>& a, int target) {
    for (int i = 0; i < (int)a.size(); i++)
        if (a[i] == target) return i;
    return -1;
}`,
    java: raw`static int linearSearch(int[] a, int target) {
    for (int i = 0; i < a.length; i++)
        if (a[i] == target) return i;
    return -1;
}`,
  },
  real: [
    { t: 'Ctrl+F in a small file', d: 'Text editors scan characters one by one for short documents.' },
    { t: 'Finding a contact in a short list', d: 'A phone with 20 contacts just scans them all.' },
    { t: 'Checking a shopping cart', d: '"Is this item already in my cart?" for a handful of items.' },
  ],
  scenario: { title: 'Find your parcel on the delivery shelf', story: 'A delivery shelf has parcels in random order labelled with house numbers. You need parcel 42. The shelf is not sorted, so you check each one.', input: { a: [17, 8, 33, 42, 5, 29], t: 42 }, takeaway: 'Unsorted data with a single lookup → linear search is the right, simple choice.' },
  quiz: [
    { q: 'Worst case number of comparisons for linear search on n items?', o: ['1', 'log n', 'n', 'n²'], a: 2, why: 'If the target is last or missing, every item is checked.' },
    { q: 'Linear search needs the list to be…', o: ['Sorted', 'Unsorted', 'Either: order does not matter', 'Of unique values'], a: 2, why: 'It looks at every item, so the order does not matter.' },
    { q: 'You will search the same 1,000,000 items 10,000 times. Best plan?', o: ['Linear search each time', 'Sort once, then binary search (or use a hash set)', 'Bubble sort each time', 'Random guesses'], a: 1, why: 'Paying the sort cost once makes every later search fast.' },
  ],
  problems: [['Find the index of the first occurrence', 'Easy'], ['Check if an element exists in an array', 'Easy'], ['Count occurrences of a number', 'Easy']],
});

add({
  id: 'binary', name: 'Binary Search', cat: 'search', level: 'Beginner',
  tc: ['O(1)', 'O(log n)', 'O(log n)'], sc: 'O(1)',
  short: 'On sorted data, check the middle and throw away half every step.',
  idea: 'Look at the middle item. If it is the target, done. If the target is bigger, it must be in the right half; if smaller, the left half. Each step halves the search space, so 1,000,000 items need only about 20 steps.',
  analogy: 'Guessing a number between 1 and 100 when someone says "higher" or "lower". You always guess the middle.',
  steps: ['Set lo = 0 and hi = n - 1.', 'While lo ≤ hi, take mid = (lo + hi) / 2.', 'If a[mid] equals the target, return mid.', 'If a[mid] < target, move lo to mid + 1.', 'Otherwise move hi to mid - 1.', 'If the loop ends, the target is not there.'],
  when: ['The data is sorted (or can be sorted once).', 'The answer is "monotonic": once something becomes true it stays true (e.g. "smallest speed that finishes on time"). This is called binary search on the answer.'],
  tips: ['Write mid = lo + (hi - lo) / 2 to avoid integer overflow in C++/Java.', 'Decide clearly: is hi inclusive or exclusive? Stick to one style.', 'For "first position where X is true", keep searching left after a match.'],
  mistakes: ['Using it on unsorted data.', 'Infinite loop: writing lo = mid instead of mid + 1.', 'Wrong loop condition (lo < hi vs lo <= hi) for your style.'],
  code: {
    py: raw`def binary_search(a, target):
    lo, hi = 0, len(a) - 1
    while lo <= hi:
        mid = (lo + hi) // 2
        if a[mid] == target:
            return mid
        if a[mid] < target:
            lo = mid + 1
        else:
            hi = mid - 1
    return -1`,
    cpp: raw`int binarySearch(const vector<int>& a, int target) {
    int lo = 0, hi = (int)a.size() - 1;
    while (lo <= hi) {
        int mid = lo + (hi - lo) / 2;
        if (a[mid] == target) return mid;
        if (a[mid] < target) lo = mid + 1;
        else hi = mid - 1;
    }
    return -1;
}`,
    java: raw`static int binarySearch(int[] a, int target) {
    int lo = 0, hi = a.length - 1;
    while (lo <= hi) {
        int mid = lo + (hi - lo) / 2;
        if (a[mid] == target) return mid;
        if (a[mid] < target) lo = mid + 1;
        else hi = mid - 1;
    }
    return -1;
}`,
  },
  real: [
    { t: 'Dictionary and phone book lookup', d: 'Open near the middle, then go left or right.' },
    { t: 'Git bisect', d: 'Finds the commit that introduced a bug by testing the middle commit each time.' },
    { t: 'Database indexes', d: 'B-trees use the same "go left or right" idea to find rows in milliseconds.' },
    { t: 'Autocomplete', d: 'Find where a prefix starts in a sorted word list.' },
  ],
  scenario: { title: 'Find a roll number in the sorted result list', story: 'The exam result sheet lists roll numbers in increasing order. Find roll number 512 quickly instead of reading the whole sheet.', input: { a: [101, 145, 203, 288, 340, 377, 412, 455, 512, 598, 640, 702], t: 512 }, takeaway: 'Sorted list + many lookups → binary search: about log₂(n) checks.' },
  quiz: [
    { q: 'How many steps (at most) does binary search need for 1,024 sorted items?', o: ['10–11', '100', '512', '1024'], a: 0, why: 'log₂(1024) = 10, so about 10–11 comparisons.' },
    { q: 'What must be true before using binary search?', o: ['No duplicates', 'Data is sorted', 'Size is a power of 2', 'Data is in a linked list'], a: 1, why: 'Throwing away half only works if order tells us where the target can be.' },
    { q: 'a[mid] < target. What do you do?', o: ['hi = mid - 1', 'lo = mid + 1', 'return -1', 'lo = mid'], a: 1, why: 'The target is bigger, so it lies to the right of mid.' },
  ],
  problems: [['Search insert position', 'Easy'], ['First and last position of an element', 'Medium'], ['Search in a rotated sorted array', 'Medium'], ['Koko eating bananas (binary search on answer)', 'Medium'], ['Median of two sorted arrays', 'Hard']],
});

add({
  id: 'bubble', name: 'Bubble Sort', cat: 'sort', level: 'Beginner',
  tc: ['O(n)', 'O(n²)', 'O(n²)'], sc: 'O(1)',
  short: 'Swap neighbours that are out of order; big values bubble to the end.',
  idea: 'Walk through the list comparing each pair of neighbours and swap them if they are in the wrong order. After one pass, the largest value is at the end. Repeat for the rest. If a pass makes no swaps, the list is sorted.',
  analogy: 'Bubbles in water: the biggest bubble rises to the top first.',
  steps: ['Compare a[0] and a[1]; swap if a[0] > a[1].', 'Move one step right and repeat until the end.', 'The largest item is now last; ignore it.', 'Repeat passes until a pass has no swaps.'],
  when: ['Learning how sorting works.', 'Tiny or nearly-sorted lists (with the early-stop check).'],
  tips: ['Add a "swapped" flag: if no swaps in a pass, stop. Best case becomes O(n).', 'In real code use the built-in sort (sorted() / std::sort / Arrays.sort).'],
  mistakes: ['Inner loop running to n-1 every time (wasted work: the end is already sorted).', 'Forgetting the early exit.'],
  code: {
    py: raw`def bubble_sort(a):
    n = len(a)
    for i in range(n - 1):
        swapped = False
        for j in range(n - 1 - i):
            if a[j] > a[j + 1]:
                a[j], a[j + 1] = a[j + 1], a[j]
                swapped = True
        if not swapped:
            break
    return a`,
    cpp: raw`void bubbleSort(vector<int>& a) {
    int n = a.size();
    for (int i = 0; i < n - 1; i++) {
        bool swapped = false;
        for (int j = 0; j < n - 1 - i; j++)
            if (a[j] > a[j + 1]) { swap(a[j], a[j + 1]); swapped = true; }
        if (!swapped) break;
    }
}`,
    java: raw`static void bubbleSort(int[] a) {
    int n = a.length;
    for (int i = 0; i < n - 1; i++) {
        boolean swapped = false;
        for (int j = 0; j < n - 1 - i; j++)
            if (a[j] > a[j + 1]) { int t = a[j]; a[j] = a[j + 1]; a[j + 1] = t; swapped = true; }
        if (!swapped) break;
    }
}`,
  },
  real: [
    { t: 'Teaching and interviews', d: 'The classic first sorting algorithm, used to explain swaps and passes.' },
    { t: 'Nearly sorted sensor data', d: 'With early exit it fixes one or two out-of-place readings in one pass.' },
  ],
  scenario: { title: 'Line up students by height', story: 'Students stand in a row. The teacher lets each pair of neighbours swap if the left one is taller. After a few passes the row is sorted.', input: { a: [150, 142, 165, 138, 158, 147] }, takeaway: 'Easy to explain, but O(n²): fine for 6 students, too slow for 1 million records.' },
  quiz: [
    { q: 'After the first full pass of bubble sort, which item is surely in place?', o: ['The smallest', 'The largest', 'The middle one', 'None'], a: 1, why: 'The largest keeps being swapped right until it reaches the end.' },
    { q: 'Best case time with the early-exit flag?', o: ['O(1)', 'O(n)', 'O(n log n)', 'O(n²)'], a: 1, why: 'Already sorted → one pass, no swaps, stop.' },
    { q: 'Is bubble sort stable (keeps equal items in order)?', o: ['Yes', 'No'], a: 0, why: 'It only swaps when a[j] > a[j+1], never equal items.' },
  ],
  problems: [['Sort an array (implement bubble sort)', 'Easy'], ['Count swaps needed by bubble sort', 'Easy'], ['Move all zeros to the end', 'Easy']],
});

add({
  id: 'selection', name: 'Selection Sort', cat: 'sort', level: 'Beginner',
  tc: ['O(n²)', 'O(n²)', 'O(n²)'], sc: 'O(1)',
  short: 'Find the minimum of the unsorted part, put it at the front.',
  idea: 'Split the list into a sorted part (left) and unsorted part (right). Each round, select the smallest item from the unsorted part and swap it to the end of the sorted part.',
  analogy: 'Picking players for a team: each round you pick the best remaining one.',
  steps: ['For i from 0 to n-2:', 'Find the index of the smallest item in a[i..n-1].', 'Swap it with a[i].', 'Now a[0..i] is sorted.'],
  when: ['Swaps (writes) are expensive, e.g. writing to flash memory: it does at most n-1 swaps.', 'Small lists.'],
  tips: ['It always does ~n²/2 comparisons, even on sorted input.', 'Good to contrast with insertion sort, which adapts to sorted input.'],
  mistakes: ['Swapping inside the inner loop (that turns it into a slower bubble sort).', 'Assuming it is stable: the long swap can reorder equal items.'],
  code: {
    py: raw`def selection_sort(a):
    n = len(a)
    for i in range(n - 1):
        m = i
        for j in range(i + 1, n):
            if a[j] < a[m]:
                m = j
        a[i], a[m] = a[m], a[i]
    return a`,
    cpp: raw`void selectionSort(vector<int>& a) {
    int n = a.size();
    for (int i = 0; i < n - 1; i++) {
        int m = i;
        for (int j = i + 1; j < n; j++)
            if (a[j] < a[m]) m = j;
        swap(a[i], a[m]);
    }
}`,
    java: raw`static void selectionSort(int[] a) {
    for (int i = 0; i < a.length - 1; i++) {
        int m = i;
        for (int j = i + 1; j < a.length; j++)
            if (a[j] < a[m]) m = j;
        int t = a[i]; a[i] = a[m]; a[m] = t;
    }
}`,
  },
  real: [
    { t: 'Flash / EEPROM storage', d: 'Fewest writes of the simple sorts, which saves memory wear.' },
    { t: 'Top-k by hand', d: 'Running only k rounds gives the k smallest items.' },
  ],
  scenario: { title: 'Arrange books by page count', story: 'You have a small shelf. Each round you find the thinnest remaining book and place it next in line.', input: { a: [320, 120, 450, 210, 90, 280] }, takeaway: 'Simple and few swaps, but always O(n²) comparisons.' },
  quiz: [
    { q: 'Maximum number of swaps selection sort does on n items?', o: ['n - 1', 'n²', 'n log n', '1'], a: 0, why: 'One swap per round, n-1 rounds.' },
    { q: 'Time on an already sorted list?', o: ['O(n)', 'O(n log n)', 'O(n²)', 'O(1)'], a: 2, why: 'It still scans the whole unsorted part every round.' },
  ],
  problems: [['Find the k smallest elements', 'Easy'], ['Sort colors (0s, 1s, 2s)', 'Medium']],
});

add({
  id: 'insertion', name: 'Insertion Sort', cat: 'sort', level: 'Beginner',
  tc: ['O(n)', 'O(n²)', 'O(n²)'], sc: 'O(1)',
  short: 'Take the next item and slide it left into its correct spot.',
  idea: 'The left part is always sorted. Take the next item (the key) and shift bigger items one step right until the key fits.',
  analogy: 'Sorting playing cards in your hand: pick up a card and insert it where it belongs.',
  steps: ['Start from i = 1 (one card is already "sorted").', 'key = a[i].', 'Shift every item bigger than key one step right.', 'Put key in the gap.', 'Repeat for every i.'],
  when: ['Small lists (< ~20 items): real libraries switch to insertion sort for small pieces.', 'Nearly sorted data: runs in almost O(n).', 'Data arriving one item at a time (online sorting).'],
  tips: ['Python\'s Timsort and C++\'s introsort use insertion sort inside for small chunks.', 'Count shifts = number of inversions in the array.'],
  mistakes: ['Overwriting key before saving it.', 'Using >= instead of > (breaks stability).'],
  code: {
    py: raw`def insertion_sort(a):
    for i in range(1, len(a)):
        key, j = a[i], i - 1
        while j >= 0 and a[j] > key:
            a[j + 1] = a[j]
            j -= 1
        a[j + 1] = key
    return a`,
    cpp: raw`void insertionSort(vector<int>& a) {
    for (int i = 1; i < (int)a.size(); i++) {
        int key = a[i], j = i - 1;
        while (j >= 0 && a[j] > key) { a[j + 1] = a[j]; j--; }
        a[j + 1] = key;
    }
}`,
    java: raw`static void insertionSort(int[] a) {
    for (int i = 1; i < a.length; i++) {
        int key = a[i], j = i - 1;
        while (j >= 0 && a[j] > key) { a[j + 1] = a[j]; j--; }
        a[j + 1] = key;
    }
}`,
  },
  real: [
    { t: 'Inside library sorts', d: 'Timsort (Python, Java objects) uses it on small runs.' },
    { t: 'Leaderboards', d: 'When one score changes, slide it to its new rank.' },
    { t: 'Card games', d: 'Exactly how most people sort a hand of cards.' },
  ],
  scenario: { title: 'Update a live leaderboard', story: 'A game leaderboard is sorted. New scores arrive one by one and slide into place.', input: { a: [10, 25, 31, 47, 52, 38] }, takeaway: 'Nearly sorted data → insertion sort is close to O(n).' },
  quiz: [
    { q: 'Insertion sort on an already sorted list takes…', o: ['O(1)', 'O(n)', 'O(n log n)', 'O(n²)'], a: 1, why: 'Each key is compared once and stays where it is.' },
    { q: 'Which real sort uses insertion sort for small pieces?', o: ['Timsort', 'Counting sort', 'Radix sort', 'None'], a: 0, why: 'Timsort sorts small runs with insertion sort.' },
  ],
  problems: [['Insertion sort list (linked list)', 'Medium'], ['Count inversions', 'Medium']],
});

add({
  id: 'merge', name: 'Merge Sort', cat: 'sort', level: 'Intermediate',
  tc: ['O(n log n)', 'O(n log n)', 'O(n log n)'], sc: 'O(n)',
  short: 'Split in half, sort each half, merge the two sorted halves.',
  idea: 'Divide and conquer: a list of 1 item is already sorted. Split the list into halves until pieces are size 1, then merge pairs of sorted pieces by repeatedly taking the smaller front item.',
  analogy: 'Two sorted piles of exam papers: to combine them, always take the top paper with the lower roll number.',
  steps: ['If the list has 0 or 1 item, return.', 'Split into left and right halves.', 'Sort each half (recursively).', 'Merge: compare the fronts, take the smaller, repeat.', 'Copy whatever is left.'],
  when: ['You need guaranteed O(n log n).', 'You need a stable sort.', 'Sorting linked lists or huge files on disk (external sorting).', 'Counting inversions.'],
  tips: ['The merge step is a two-pointer technique; practice it alone.', 'Recursion depth is log n; total work per level is n.'],
  mistakes: ['Forgetting to copy the leftover items after one half runs out.', 'Wrong mid for small ranges causing infinite recursion.'],
  code: {
    py: raw`def merge_sort(a):
    if len(a) <= 1:
        return a
    mid = len(a) // 2
    left, right = merge_sort(a[:mid]), merge_sort(a[mid:])
    out, i, j = [], 0, 0
    while i < len(left) and j < len(right):
        if left[i] <= right[j]:
            out.append(left[i]); i += 1
        else:
            out.append(right[j]); j += 1
    return out + left[i:] + right[j:]`,
    cpp: raw`void mergeSort(vector<int>& a, int lo, int hi) {
    if (lo >= hi) return;
    int mid = (lo + hi) / 2;
    mergeSort(a, lo, mid); mergeSort(a, mid + 1, hi);
    vector<int> tmp;
    int i = lo, j = mid + 1;
    while (i <= mid && j <= hi) tmp.push_back(a[i] <= a[j] ? a[i++] : a[j++]);
    while (i <= mid) tmp.push_back(a[i++]);
    while (j <= hi) tmp.push_back(a[j++]);
    for (int k = 0; k < (int)tmp.size(); k++) a[lo + k] = tmp[k];
}`,
    java: raw`static void mergeSort(int[] a, int lo, int hi) {
    if (lo >= hi) return;
    int mid = (lo + hi) / 2;
    mergeSort(a, lo, mid); mergeSort(a, mid + 1, hi);
    int[] tmp = new int[hi - lo + 1];
    int i = lo, j = mid + 1, k = 0;
    while (i <= mid && j <= hi) tmp[k++] = a[i] <= a[j] ? a[i++] : a[j++];
    while (i <= mid) tmp[k++] = a[i++];
    while (j <= hi) tmp[k++] = a[j++];
    System.arraycopy(tmp, 0, a, lo, tmp.length);
}`,
  },
  real: [
    { t: 'Sorting huge files', d: 'Databases sort data bigger than RAM by sorting chunks and merging them (external merge sort).' },
    { t: 'Java object sort and Python sorted()', d: 'Timsort is a merge sort hybrid, chosen because it is stable.' },
    { t: 'Merging sorted feeds', d: 'Combining sorted logs from many servers by time.' },
  ],
  scenario: { title: 'Combine delivery times from two warehouses', story: 'Orders from many branches are split, sorted by delivery time locally, and merged into one schedule.', input: { a: [14, 9, 22, 5, 17, 11, 3, 19] }, takeaway: 'Guaranteed O(n log n) and stable → the go-to for big or linked data.' },
  quiz: [
    { q: 'Extra memory used by merge sort on arrays?', o: ['O(1)', 'O(log n)', 'O(n)', 'O(n²)'], a: 2, why: 'Merging needs a temporary array.' },
    { q: 'Worst-case time of merge sort?', o: ['O(n)', 'O(n log n)', 'O(n²)', 'O(2ⁿ)'], a: 1, why: 'log n levels, n work per level, always.' },
    { q: 'Which technique is merge sort an example of?', o: ['Greedy', 'Divide and conquer', 'Backtracking', 'Hashing'], a: 1, why: 'Split the problem, solve the parts, combine.' },
  ],
  problems: [['Merge two sorted lists', 'Easy'], ['Sort a linked list', 'Medium'], ['Count inversions in an array', 'Medium'], ['Merge k sorted lists', 'Hard']],
});

add({
  id: 'quick', name: 'Quick Sort', cat: 'sort', level: 'Intermediate',
  tc: ['O(n log n)', 'O(n log n)', 'O(n²)'], sc: 'O(log n)',
  short: 'Pick a pivot, put smaller items left and bigger right, recurse.',
  idea: 'Choose a pivot. Partition: move every item smaller than the pivot to its left, bigger ones to its right. The pivot is now in its final spot. Sort the two sides the same way.',
  analogy: 'A teacher says "everyone shorter than Ravi go left, taller go right". Ravi is now in the right spot; repeat in each group.',
  steps: ['Pick a pivot (here: last item).', 'i = lo. For each j from lo to hi-1: if a[j] < pivot, swap a[i] and a[j], i++.', 'Swap the pivot into position i.', 'Quick sort the left part and the right part.'],
  when: ['General-purpose in-memory sorting: usually the fastest in practice.', 'Quickselect (k-th smallest) uses the same partition.'],
  tips: ['Pick a random pivot (or median of three) to avoid the O(n²) worst case on sorted input.', 'C++ std::sort is introsort: quick sort that falls back to heap sort if recursion gets too deep.'],
  mistakes: ['Always using the first/last item as pivot on sorted input → O(n²).', 'Off-by-one in the partition loop.', 'Not handling many equal values (use 3-way partition).'],
  code: {
    py: raw`def quick_sort(a, lo=0, hi=None):
    if hi is None:
        hi = len(a) - 1
    if lo >= hi:
        return a
    pivot, i = a[hi], lo
    for j in range(lo, hi):
        if a[j] < pivot:
            a[i], a[j] = a[j], a[i]
            i += 1
    a[i], a[hi] = a[hi], a[i]
    quick_sort(a, lo, i - 1)
    quick_sort(a, i + 1, hi)
    return a`,
    cpp: raw`void quickSort(vector<int>& a, int lo, int hi) {
    if (lo >= hi) return;
    int pivot = a[hi], i = lo;
    for (int j = lo; j < hi; j++)
        if (a[j] < pivot) swap(a[i++], a[j]);
    swap(a[i], a[hi]);
    quickSort(a, lo, i - 1);
    quickSort(a, i + 1, hi);
}`,
    java: raw`static void quickSort(int[] a, int lo, int hi) {
    if (lo >= hi) return;
    int pivot = a[hi], i = lo;
    for (int j = lo; j < hi; j++)
        if (a[j] < pivot) { int t = a[i]; a[i] = a[j]; a[j] = t; i++; }
    int t = a[i]; a[i] = a[hi]; a[hi] = t;
    quickSort(a, lo, i - 1);
    quickSort(a, i + 1, hi);
}`,
  },
  real: [
    { t: 'Standard library sorts', d: 'C++ std::sort and Java\'s sort for primitive arrays are quick sort variants.' },
    { t: 'k-th largest / median', d: 'Quickselect finds the median salary or 95th percentile latency in O(n) average.' },
  ],
  scenario: { title: 'Rank products by price', story: 'An online store sorts thousands of product prices in memory for a "Price: low to high" filter.', input: { a: [499, 199, 899, 299, 999, 149, 599] }, takeaway: 'Fast average case and in place, but randomize the pivot.' },
  quiz: [
    { q: 'When does quick sort hit O(n²)?', o: ['Random data', 'The pivot is always the smallest or largest', 'All items are distinct', 'n is even'], a: 1, why: 'Partitions become sizes n-1 and 0 every time.' },
    { q: 'After one partition, the pivot is…', o: ['At index 0', 'In its final sorted position', 'Removed', 'At the end'], a: 1, why: 'Everything left is smaller and everything right is bigger.' },
    { q: 'Is quick sort stable?', o: ['Yes', 'No (not in the usual in-place form)'], a: 1, why: 'Long-distance swaps can reorder equal items.' },
  ],
  problems: [['Kth largest element in an array', 'Medium'], ['Sort colors (Dutch national flag)', 'Medium'], ['Sort an array', 'Medium']],
});

add({
  id: 'heap', name: 'Heap Sort', cat: 'sort', level: 'Intermediate',
  tc: ['O(n log n)', 'O(n log n)', 'O(n log n)'], sc: 'O(1)',
  short: 'Build a max-heap, then repeatedly move the max to the end.',
  idea: 'A heap is a tree stored in an array where every parent is ≥ its children (children of i are at 2i+1 and 2i+2). The root is the maximum. Swap it to the end, shrink the heap, fix the root by sinking it down (heapify), repeat.',
  analogy: 'A sports knockout tournament: the champion rises to the top. Remove the champion and the next best rises.',
  steps: ['Build a max-heap by heapifying from index n/2-1 down to 0.', 'Swap a[0] (max) with the last item of the heap.', 'Shrink the heap size by 1.', 'Heapify from the root.', 'Repeat until the heap has one item.'],
  when: ['Guaranteed O(n log n) with O(1) extra memory.', 'The heap itself (priority queue) is everywhere: schedulers, Dijkstra, top-k.'],
  tips: ['Learn the heap data structure well: priority queues are used far more than heap sort itself.', 'Python: heapq (min-heap). C++: priority_queue (max-heap). Java: PriorityQueue (min-heap).'],
  mistakes: ['Wrong child indexes (2i and 2i+1 are for 1-based arrays).', 'Heapifying from index 0 upward when building (must go from the last parent down to 0).'],
  code: {
    py: raw`def heapify(a, i, size):
    while True:
        big, l, r = i, 2 * i + 1, 2 * i + 2
        if l < size and a[l] > a[big]: big = l
        if r < size and a[r] > a[big]: big = r
        if big == i: return
        a[i], a[big] = a[big], a[i]
        i = big

def heap_sort(a):
    n = len(a)
    for i in range(n // 2 - 1, -1, -1):
        heapify(a, i, n)
    for end in range(n - 1, 0, -1):
        a[0], a[end] = a[end], a[0]
        heapify(a, 0, end)
    return a`,
    cpp: raw`void heapify(vector<int>& a, int i, int size) {
    while (true) {
        int big = i, l = 2 * i + 1, r = 2 * i + 2;
        if (l < size && a[l] > a[big]) big = l;
        if (r < size && a[r] > a[big]) big = r;
        if (big == i) return;
        swap(a[i], a[big]); i = big;
    }
}
void heapSort(vector<int>& a) {
    int n = a.size();
    for (int i = n / 2 - 1; i >= 0; i--) heapify(a, i, n);
    for (int end = n - 1; end > 0; end--) { swap(a[0], a[end]); heapify(a, 0, end); }
}`,
    java: raw`static void heapify(int[] a, int i, int size) {
    while (true) {
        int big = i, l = 2 * i + 1, r = 2 * i + 2;
        if (l < size && a[l] > a[big]) big = l;
        if (r < size && a[r] > a[big]) big = r;
        if (big == i) return;
        int t = a[i]; a[i] = a[big]; a[big] = t; i = big;
    }
}
static void heapSort(int[] a) {
    int n = a.length;
    for (int i = n / 2 - 1; i >= 0; i--) heapify(a, i, n);
    for (int end = n - 1; end > 0; end--) { int t = a[0]; a[0] = a[end]; a[end] = t; heapify(a, 0, end); }
}`,
  },
  real: [
    { t: 'Task schedulers', d: 'Operating systems pick the highest-priority job from a heap.' },
    { t: 'Top-k trending', d: 'Keep a min-heap of size k to track the top 10 hashtags in a stream.' },
    { t: 'Embedded systems', d: 'Heap sort gives a guaranteed time bound with no extra memory.' },
  ],
  scenario: { title: 'Hospital emergency queue', story: 'Patients get a severity score. The doctor always treats the most severe next: a max-heap keeps that patient at the top.', input: { a: [3, 9, 4, 7, 1, 8, 5] }, takeaway: 'Need "always the max/min next"? Use a heap (priority queue).' },
  quiz: [
    { q: 'In a 0-based array heap, the children of index i are…', o: ['i+1, i+2', '2i, 2i+1', '2i+1, 2i+2', 'i/2'], a: 2, why: 'Left = 2i+1, right = 2i+2.' },
    { q: 'Where is the maximum in a max-heap?', o: ['Last index', 'Index 0 (root)', 'Middle', 'Any leaf'], a: 1, why: 'Every parent ≥ children, so the root is the biggest.' },
    { q: 'Extra memory of heap sort?', o: ['O(1)', 'O(n)', 'O(log n)', 'O(n²)'], a: 0, why: 'It sorts inside the same array.' },
  ],
  problems: [['Kth largest element in a stream', 'Easy'], ['Top K frequent elements', 'Medium'], ['Find median from data stream', 'Hard']],
});

add({
  id: 'counting', name: 'Counting Sort', cat: 'sort', level: 'Intermediate',
  tc: ['O(n + k)', 'O(n + k)', 'O(n + k)'], sc: 'O(k)',
  short: 'Count how many times each value appears, then write them out in order.',
  idea: 'When values are small whole numbers (0..k), you don\'t need to compare. Count occurrences of each value in an array of size k+1, then write each value as many times as it was counted.',
  analogy: 'Sorting coins by putting each into the slot for its value, then emptying the slots in order.',
  steps: ['Find the max value k.', 'Create count[0..k] = 0.', 'For each item v: count[v]++.', 'For v from 0 to k: output v, count[v] times.'],
  when: ['Values are integers in a small range (ages, marks out of 100, grades).', 'As the inner step of radix sort.'],
  tips: ['Beats the O(n log n) limit because it does not compare items.', 'For a stable version (needed in radix sort) use prefix sums of counts and fill the output from the back.'],
  mistakes: ['Using it when values go up to 10⁹: the count array becomes huge.', 'Forgetting negative values (shift by the minimum).'],
  code: {
    py: raw`def counting_sort(a):
    if not a: return a
    count = [0] * (max(a) + 1)
    for v in a:
        count[v] += 1
    out = []
    for v, c in enumerate(count):
        out.extend([v] * c)
    return out`,
    cpp: raw`vector<int> countingSort(const vector<int>& a) {
    if (a.empty()) return a;
    int k = *max_element(a.begin(), a.end());
    vector<int> count(k + 1, 0), out;
    for (int v : a) count[v]++;
    for (int v = 0; v <= k; v++)
        while (count[v]--) out.push_back(v);
    return out;
}`,
    java: raw`static int[] countingSort(int[] a) {
    int k = 0; for (int v : a) k = Math.max(k, v);
    int[] count = new int[k + 1];
    for (int v : a) count[v]++;
    int[] out = new int[a.length]; int idx = 0;
    for (int v = 0; v <= k; v++)
        while (count[v]-- > 0) out[idx++] = v;
    return out;
}`,
  },
  real: [
    { t: 'Exam marks', d: 'Sort 1 million students by marks 0–100 in linear time.' },
    { t: 'Radix sort', d: 'Sorts phone numbers or IDs digit by digit using counting sort.' },
    { t: 'Histograms', d: 'The count array itself is a histogram of the data.' },
  ],
  scenario: { title: 'Sort customer ratings', story: 'An app has thousands of ratings from 1 to 5 stars. Count each star value and rebuild the list in order.', input: { a: [5, 3, 4, 5, 1, 2, 5, 4, 3, 5] }, takeaway: 'Small integer range → counting beats any comparison sort.' },
  quiz: [
    { q: 'Counting sort is a good choice when…', o: ['Values are huge', 'Values are small integers in a small range', 'Values are strings of any length', 'Data is a linked list'], a: 1, why: 'The count array has one slot per possible value.' },
    { q: 'How many comparisons between items does counting sort make?', o: ['n log n', 'n²', 'None', 'n'], a: 2, why: 'It only counts; it never compares two items.' },
  ],
  problems: [['Sort colors (count 0s, 1s, 2s)', 'Medium'], ['H-index', 'Medium'], ['Maximum gap (bucket/radix idea)', 'Medium']],
});
