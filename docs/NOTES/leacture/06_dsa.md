# DSA

- **Video:** [starts at 21:05:16](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=75916s)
- **Source code:** [DSA-Codes-in-Java](https://github.com/navinreddy20/DSA-Codes-in-Java), and an older one, [Data-Structures-using-Java](https://github.com/navinreddy20/Data-Structures-using-Java)
- **Tested with:** JDK 25. Every Java block here was compiled, and the algorithms were checked with test inputs.

The topics in the lecturer's repo are marked with **(lecture)**. The others were added to make the notes more complete.

Code blocks need `import java.util.*;` at the top of the file. Methods are `static`, so you can call them from `main`.

## 1. Data, Data Structures and Algorithms (lecture)

| Word | Meaning | Example |
|---|---|---|
| **Data** | Raw facts or values | `42`, `"Navin"`, marks of students |
| **Data structure** | A way to **store** data so it can be used well | Array, stack, tree |
| **Algorithm** | A finite list of steps to **solve** a problem | Binary search, merge sort |

**Example:** a phone book is data. Keeping it sorted by name is the data structure. Opening the middle page and choosing a half is the algorithm.

The two belong together: binary search needs a sorted array.

### A good algorithm

- has clear steps, and zero or more inputs
- gives at least one output
- **ends** after a finite number of steps
- is correct for every valid input
- uses little time and memory

## 2. Types of Data Structures

```text
Data structures
├── Primitive: int, double, char, boolean ...
└── Non-primitive
    ├── Linear: elements in a row
    │   ├── Array
    │   ├── Linked list
    │   ├── Stack
    │   └── Queue, deque
    └── Non-linear: elements branch or connect
        ├── Tree: BST, heap, trie
        ├── Graph
        └── Hash table (usually put here, because it has no order)
```

| | Static | Dynamic |
|---|---|---|
| Size | Fixed when created | Grows and shrinks |
| Example | Array | `ArrayList`, linked list |

### ADT: Abstract Data Type

An **ADT** says **what** you can do. A data structure says **how** it is done.

| ADT (what) | Implementation (how) |
|---|---|
| List | `ArrayList` (array), `LinkedList` (nodes) |
| Stack | Array or linked list |
| Map | `HashMap` (hash table), `TreeMap` (balanced tree) |

In Java an ADT is usually an **interface**. That is why you write `List<Integer> nums = new ArrayList<>();`.

## 3. Time and Space Complexity (lecture)

Seconds are a bad measure, because computers have different speeds. So we count how the number of **steps grows** when the input size `n` grows.

### Notations

| Notation | Meaning | Simple idea |
|---|---|---|
| **Big O** `O(f)` | Upper bound | It grows **at most** this fast |
| **Omega** `Ω(f)` | Lower bound | It grows **at least** this fast |
| **Theta** `Θ(f)` | Both | It grows **exactly** this fast |

Best, average and worst case are something different: they say **which input** you look at. Interviews normally ask for Big O of the worst case.

### Common complexities

| Big O | Name | Example | Steps for n = 1000 |
|---|---|---|---|
| `O(1)` | Constant | `arr[5]` | 1 |
| `O(log n)` | Logarithmic | Binary search | 10 |
| `O(n)` | Linear | Linear search | 1,000 |
| `O(n log n)` | Linearithmic | Merge sort | 10,000 |
| `O(n²)` | Quadratic | Bubble sort | 1,000,000 |
| `O(n³)` | Cubic | Floyd-Warshall | 10⁹ |
| `O(2ⁿ)` | Exponential | All subsets | Impossible |
| `O(n!)` | Factorial | All orders | Impossible |

### Rules

1. **Drop constants:** `O(3n)` is `O(n)`.
2. **Keep the largest term:** `O(n² + n)` is `O(n²)`.
3. **Steps one after another are added:** `O(n + m)`.
4. **Nested loops are multiplied:** `O(n × m)`.
5. **A loop that halves or doubles** is `O(log n)`.

```java
for (int i = 0; i < n; i++) { }              // O(n)

for (int i = 0; i < n; i++)
    for (int j = 0; j < n; j++) { }          // O(n²)

for (int i = 0; i < n; i++)
    for (int j = i + 1; j < n; j++) { }      // n(n-1)/2, still O(n²)

for (int i = 1; i < n; i *= 2) { }           // O(log n)
```

### Space complexity

How much **extra** memory is used.

| Code | Extra space |
|---|---|
| A few variables | `O(1)`, called **in place** |
| A copy of the array | `O(n)` |
| Recursion with depth `d` | `O(d)`, for the call stack |

### Amortized time

`ArrayList.add` is usually `O(1)`. When the array is full, it copies everything to a larger one, which is `O(n)`. This happens so rarely that the **average over many calls** is `O(1)`. It is called **amortized O(1)**, like `vector::push_back` in C++.

### Which complexity is fast enough?

For about one second (rough values):

| n up to | Acceptable |
|---|---|
| 10 | `O(n!)` |
| 20 | `O(2ⁿ)` |
| 400 | `O(n³)` |
| 5,000 | `O(n²)` |
| 10⁶ | `O(n log n)` |
| 10⁷ to 10⁸ | `O(n)` |
| 10¹⁸ | `O(log n)` |

## 4. Array

An **array** stores elements of one type **next to each other** in memory. So Java can calculate the place of any index directly:

```text
address of arr[i] = start + i × size of one element
```

| Operation | Time |
|---|---|
| Read or write by index | `O(1)` |
| Search, unsorted | `O(n)` |
| Search, sorted | `O(log n)` |
| Insert or delete at the end (if there is room) | `O(1)` |
| Insert or delete at the start or middle | `O(n)`, the rest must move |

```java
static int[] insertAt(int[] arr, int index, int value) {
    int[] result = new int[arr.length + 1];
    for (int i = 0; i < index; i++) result[i] = arr[i];
    result[index] = value;
    for (int i = index; i < arr.length; i++) result[i + 1] = arr[i];
    return result;
}

static int[] deleteAt(int[] arr, int index) {
    int[] result = new int[arr.length - 1];
    for (int i = 0; i < index; i++) result[i] = arr[i];
    for (int i = index + 1; i < arr.length; i++) result[i - 1] = arr[i];
    return result;
}

static void reverse(int[] arr) {
    for (int i = 0, j = arr.length - 1; i < j; i++, j--) {
        int temp = arr[i];
        arr[i] = arr[j];
        arr[j] = temp;
    }
}
```

### Dynamic array

An array cannot grow. `ArrayList` creates a bigger array and copies. This is the idea:

```java
class DynamicArray {
    private int[] data = new int[2];
    private int size = 0;

    void add(int value) {                                  // amortized O(1)
        if (size == data.length)
            data = Arrays.copyOf(data, data.length * 2);
        data[size++] = value;
    }

    int get(int index) {                                   // O(1)
        if (index < 0 || index >= size)
            throw new IndexOutOfBoundsException("Index " + index);
        return data[index];
    }

    int size() { return size; }
}
```

The real `ArrayList` grows by about half, not double.

### 2D array

`int[][] grid = new int[rows][cols];` is an array of arrays. Visiting all cells is `O(rows × cols)`.

## 5. Linear Search (lecture)

Check every element from the start. The array does **not** need to be sorted.

```java
static int linearSearch(int[] nums, int target) {
    for (int i = 0; i < nums.length; i++) {
        if (nums[i] == target) return i;
    }
    return -1;
}
```

| Best | Average | Worst | Space |
|---|---|---|---|
| `O(1)` | `O(n)` | `O(n)` | `O(1)` |

## 6. Binary Search (lecture)

The array must be **sorted**. Look at the middle and throw away the half that cannot contain the target.

```text
target = 11     [1, 2, 3, 5, 7, 9, 10, 11, 13]
                 L           M              R     7 < 11, go right
                                9  10  11  13
                                L  M        R     10 < 11, go right
                                       11  13
                                       LM   R     found
```

```java
static int binarySearch(int[] nums, int target) {
    int left = 0;
    int right = nums.length - 1;
    while (left <= right) {
        int mid = left + (right - left) / 2;
        if (nums[mid] == target) return mid;
        else if (nums[mid] < target) left = mid + 1;
        else right = mid - 1;
    }
    return -1;
}
```

The lecturer also shows the recursive form:

```java
static int binarySearch(int[] nums, int target, int left, int right) {
    if (left > right) return -1;
    int mid = left + (right - left) / 2;
    if (nums[mid] == target) return mid;
    if (nums[mid] < target) return binarySearch(nums, target, mid + 1, right);
    return binarySearch(nums, target, left, mid - 1);
}
```

| | Best | Worst | Space |
|---|---|---|---|
| Loop | `O(1)` | `O(log n)` | `O(1)` |
| Recursion | `O(1)` | `O(log n)` | `O(log n)` |

The lecturer compares the steps for 1000 elements when the target is missing: linear search needs 1000, binary search at most 10.

**Why not `(left + right) / 2`?** The repo uses it. For very large indexes, the sum can be bigger than `int` allows and become negative. `left + (right - left) / 2` is always safe.

### Lower and upper bound

Java's arrays have no `lower_bound` like C++. Write it yourself:

```java
static int lowerBound(int[] nums, int target) {     // first index with value >= target
    int left = 0, right = nums.length;
    while (left < right) {
        int mid = left + (right - left) / 2;
        if (nums[mid] < target) left = mid + 1;
        else right = mid;
    }
    return left;
}

static int upperBound(int[] nums, int target) {     // first index with value > target
    int left = 0, right = nums.length;
    while (left < right) {
        int mid = left + (right - left) / 2;
        if (nums[mid] <= target) left = mid + 1;
        else right = mid;
    }
    return left;
}
```

`upperBound - lowerBound` is the number of times the value occurs.

`Arrays.binarySearch(nums, target)` exists. If the value is missing, it returns `-(insertion point) - 1`. With duplicates, it can return any of them.

## 7. Sorting: the Basics

Sorting puts elements in order. Words you need:

| Word | Meaning |
|---|---|
| **In place** | Needs almost no extra memory |
| **Stable** | Equal elements keep their old order |
| **Adaptive** | Faster when the input is almost sorted |
| **Comparison sort** | Only compares elements. It cannot be better than `O(n log n)` in the worst case |

**Why stable matters:** students are sorted by name. Now you sort by marks. With a stable sort, students with equal marks are still in name order.

Several methods below use this helper:

```java
static void swap(int[] arr, int i, int j) {
    int temp = arr[i];
    arr[i] = arr[j];
    arr[j] = temp;
}
```

Java passes a copy of each `int`, so `swap(a, b)` with two variables cannot work. Passing the **array** works.

## 8. Bubble Sort (lecture)

Compare neighbours and swap them if they are in the wrong order. After each round, the **largest** element is at the end.

```text
6 5 2 8 9 4   ->   5 2 6 8 4 9   ->   2 5 6 4 8 9   ->   2 5 4 6 8 9   ->   2 4 5 6 8 9
```

```java
static void bubbleSort(int[] nums) {
    int n = nums.length;
    for (int i = 0; i < n - 1; i++) {
        boolean swapped = false;
        for (int j = 0; j < n - i - 1; j++) {
            if (nums[j] > nums[j + 1]) {
                swap(nums, j, j + 1);
                swapped = true;
            }
        }
        if (!swapped) break;        // already sorted
    }
}
```

The repo's version has no `swapped` check, so it needs `O(n²)` even for a sorted array. With it, the best case is `O(n)`.

## 9. Selection Sort (lecture)

Find the **smallest** element in the unsorted part and swap it to the front.

```text
6 5 2 8 9 4  ->  2 5 6 8 9 4  ->  2 4 6 8 9 5  ->  2 4 5 8 9 6  ->  2 4 5 6 9 8  ->  2 4 5 6 8 9
```

```java
static void selectionSort(int[] nums) {
    for (int i = 0; i < nums.length - 1; i++) {
        int minIndex = i;
        for (int j = i + 1; j < nums.length; j++) {
            if (nums[j] < nums[minIndex]) minIndex = j;
        }
        swap(nums, i, minIndex);
    }
}
```

It is always `O(n²)`, but makes at most `n - 1` swaps. It is not stable.

## 10. Insertion Sort (lecture)

Like sorting playing cards in your hand: take the next card and slide it into its place on the left.

```text
5 6 2 3 1   key = 6  ->  5 6 2 3 1
            key = 2  ->  2 5 6 3 1
            key = 3  ->  2 3 5 6 1
            key = 1  ->  1 2 3 5 6
```

```java
static void insertionSort(int[] arr) {
    for (int i = 1; i < arr.length; i++) {
        int key = arr[i];
        int j = i - 1;
        while (j >= 0 && arr[j] > key) {
            arr[j + 1] = arr[j];
            j--;
        }
        arr[j + 1] = key;
    }
}
```

It is `O(n²)` in the worst case, but `O(n)` for an almost sorted array. It is also very fast for small arrays, so Java's own sort uses it for small parts.

## 11. Recursion (lecture)

A method that **calls itself** with a smaller problem. It needs:

1. a **base case**, where it stops
2. a **recursive case**, which moves towards the base case

```java
static long fact(int n) {
    if (n == 0) return 1;            // base case
    return n * fact(n - 1);          // recursive case
}
```

```text
fact(3) = 3 * fact(2)
              2 * fact(1)
                  1 * fact(0)
                      1
        = 3 * 2 * 1 * 1 = 6
```

Each call waits on the **call stack**, so `fact(n)` uses `O(n)` space. Without a base case you get `StackOverflowError`.

With `int`, the result is wrong from `13!`. With `long`, from `21!`. Java gives no warning. For larger values use `BigInteger`.

### Time of a recursion

| Recurrence | Result | Example |
|---|---|---|
| `T(n) = T(n-1) + O(1)` | `O(n)` | Factorial |
| `T(n) = T(n/2) + O(1)` | `O(log n)` | Binary search |
| `T(n) = 2T(n/2) + O(n)` | `O(n log n)` | Merge sort |
| `T(n) = 2T(n-1) + O(1)` | `O(2ⁿ)` | Tower of Hanoi |

Java does not optimise tail recursion. A depth of some ten thousand calls can already be too much, depending on the method and the stack size. Then use a loop.

## 12. Merge Sort (lecture)

**Divide and conquer:** split in halves until one element is left, then merge sorted halves.

```text
        [8 57 9 111 6 7 75]
      [8 57 9 111]   [6 7 75]
     [8 57] [9 111]  [6 7] [75]
     [8 9 57 111]    [6 7 75]
        [6 7 8 9 57 75 111]
```

```java
static void mergeSort(int[] arr, int left, int right) {
    if (left >= right) return;
    int mid = left + (right - left) / 2;
    mergeSort(arr, left, mid);
    mergeSort(arr, mid + 1, right);
    merge(arr, left, mid, right);
}

static void merge(int[] arr, int left, int mid, int right) {
    int[] a = Arrays.copyOfRange(arr, left, mid + 1);      // the end is not included
    int[] b = Arrays.copyOfRange(arr, mid + 1, right + 1);
    int i = 0, j = 0, k = left;
    while (i < a.length && j < b.length) {
        if (a[i] <= b[j]) arr[k++] = a[i++];
        else arr[k++] = b[j++];
    }
    while (i < a.length) arr[k++] = a[i++];
    while (j < b.length) arr[k++] = b[j++];
}
```

Call it with `mergeSort(arr, 0, arr.length - 1);`.

There are `log n` levels, and each level merges `n` elements: `O(n log n)` **always**. It needs `O(n)` extra space. `<=` in the comparison makes it stable.

## 13. Quick Sort (lecture)

Choose a **pivot**. Put smaller elements on its left and the others on its right. The pivot is then in its final place. Repeat for both sides.

```java
static void quickSort(int[] arr, int low, int high) {
    if (low >= high) return;
    int pivotIndex = partition(arr, low, high);
    quickSort(arr, low, pivotIndex - 1);
    quickSort(arr, pivotIndex + 1, high);
}

static int partition(int[] arr, int low, int high) {
    int pivot = arr[high];
    int i = low - 1;
    for (int j = low; j < high; j++) {
        if (arr[j] < pivot) {
            i++;
            swap(arr, i, j);
        }
    }
    swap(arr, i + 1, high);
    return i + 1;
}
```

This is the **Lomuto** partition, as in the repo.

| Case | When | Time |
|---|---|---|
| Best, average | The pivot splits well | `O(n log n)` |
| Worst | The pivot is always the smallest or largest, for example the array is **already sorted** | `O(n²)` |

To avoid the worst case, choose a random pivot: `swap(arr, low + new Random().nextInt(high - low + 1), high);` as the first line of `partition`. Many equal elements are still slow with this partition.

It is in place (`O(log n)` average stack) but not stable.

## 14. More Sorting Algorithms

### Heap sort

Build a max heap (section 22), then move the largest element to the end again and again. `O(n log n)` always and in place, not stable.

```java
static void heapSort(int[] arr) {
    int n = arr.length;
    for (int i = n / 2 - 1; i >= 0; i--) siftDown(arr, i, n);      // O(n)
    for (int end = n - 1; end > 0; end--) {
        swap(arr, 0, end);
        siftDown(arr, 0, end);
    }
}

static void siftDown(int[] arr, int i, int size) {
    while (true) {
        int largest = i, left = 2 * i + 1, right = 2 * i + 2;
        if (left < size && arr[left] > arr[largest]) largest = left;
        if (right < size && arr[right] > arr[largest]) largest = right;
        if (largest == i) return;
        swap(arr, i, largest);
        i = largest;
    }
}
```

### Counting sort

Does not compare. It counts how often each value occurs. Good when the values are small, from `0` to `k`.

```java
static void countingSort(int[] arr, int k) {      // values 0..k
    int[] count = new int[k + 1];
    for (int x : arr) count[x]++;
    int index = 0;
    for (int value = 0; value <= k; value++)
        while (count[value]-- > 0) arr[index++] = value;
}
```

Time `O(n + k)`, space `O(k)`.

### Radix sort

Sorts numbers digit by digit, starting with the last digit, with a stable counting sort each time. This one is for numbers that are not negative:

```java
static void radixSort(int[] arr) {
    int max = 0;
    for (int x : arr) max = Math.max(max, x);
    for (long exp = 1; max / exp > 0; exp *= 10) {
        int[] count = new int[10];
        int[] output = new int[arr.length];
        for (int x : arr) count[(int) (x / exp % 10)]++;
        for (int d = 1; d < 10; d++) count[d] += count[d - 1];
        for (int i = arr.length - 1; i >= 0; i--)
            output[--count[(int) (arr[i] / exp % 10)]] = arr[i];
        System.arraycopy(output, 0, arr, 0, arr.length);
    }
}
```

Time `O(d × (n + 10))` for `d` digits.

**Bucket sort** puts values into ranges and sorts each range. **Shell sort** is insertion sort with large steps that get smaller.

### Comparison

| Algorithm | Best | Average | Worst | Space | Stable |
|---|---|---|---|---|---|
| Bubble (with check) | `O(n)` | `O(n²)` | `O(n²)` | `O(1)` | Yes |
| Selection | `O(n²)` | `O(n²)` | `O(n²)` | `O(1)` | No |
| Insertion | `O(n)` | `O(n²)` | `O(n²)` | `O(1)` | Yes |
| Merge | `O(n log n)` | `O(n log n)` | `O(n log n)` | `O(n)` | Yes |
| Quick | `O(n log n)` | `O(n log n)` | `O(n²)` | `O(log n)` | No |
| Heap | `O(n log n)` | `O(n log n)` | `O(n log n)` | `O(1)` | No |
| Counting | `O(n + k)` | `O(n + k)` | `O(n + k)` | `O(n + k)` | Yes, in its full form |
| Radix | `O(d(n + k))` | `O(d(n + k))` | `O(d(n + k))` | `O(n + k)` | Yes |

### What Java uses

| Call | Algorithm | Stable |
|---|---|---|
| `Arrays.sort(int[])` | Dual-pivot quicksort | Equal `int`s look the same, so it does not matter |
| `Arrays.sort(Object[])`, `Collections.sort`, `list.sort` | TimSort (merge + insertion) | **Yes** |

```java
int[] a = {3, 1, 2};
Arrays.sort(a);                                        // ascending

Integer[] b = {3, 1, 2};
Arrays.sort(b, Collections.reverseOrder());            // descending, needs Integer[]

int[][] pairs = {{2, 9}, {1, 5}, {2, 3}};
Arrays.sort(pairs, (x, y) -> x[0] != y[0]
        ? Integer.compare(x[0], y[0])
        : Integer.compare(x[1], y[1]));                // by first, then second
```

Do not write `x[0] - y[0]` in a comparator. The subtraction can overflow. In real projects, use Java's sort and do not write your own.

## 15. Linked List (lecture)

Elements are **nodes** anywhere in memory. Each node holds its data and a reference to the next node.

```text
head
 |
[7 | *] -> [5 | *] -> [9 | *] -> [6 | null]
```

| | Array | Linked list |
|---|---|---|
| Memory | One block | Separate nodes |
| Get element `i` | `O(1)` | `O(n)` |
| Insert or delete at the start | `O(n)` | `O(1)` |
| Insert or delete after a known node | `O(n)` | `O(1)` |
| Size | Fixed | Grows freely |
| Extra memory | None | A reference for each node |

**C++ comparison:** `Node next` is a reference, used like the pointer `Node* next`. You never call `delete`, because the garbage collector removes nodes that nobody can reach.

### Singly linked list

```java
class ListNode {
    int data;
    ListNode next;

    ListNode(int data) { this.data = data; }
}

class SinglyLinkedList {
    ListNode head;

    void addFirst(int data) {                    // O(1)
        ListNode node = new ListNode(data);
        node.next = head;
        head = node;
    }

    void add(int data) {                         // O(n), walks to the end
        ListNode node = new ListNode(data);
        if (head == null) {
            head = node;
            return;
        }
        ListNode current = head;
        while (current.next != null) current = current.next;
        current.next = node;
    }

    void insertAt(int index, int data) {         // O(n)
        if (index == 0) {
            addFirst(data);
            return;
        }
        ListNode current = head;
        for (int i = 0; i < index - 1; i++) current = current.next;
        ListNode node = new ListNode(data);
        node.next = current.next;                // first connect the new node
        current.next = node;                     // then the old one
    }

    void delete(int data) {                      // O(n)
        if (head == null) return;
        if (head.data == data) {
            head = head.next;
            return;
        }
        ListNode current = head;
        while (current.next != null && current.next.data != data) current = current.next;
        if (current.next != null) current.next = current.next.next;
    }

    void print() {
        for (ListNode n = head; n != null; n = n.next) System.out.print(n.data + " ");
        System.out.println();
    }
}
```

**Mistake in the repo:** its `delete` never checks `head`. It cannot delete the first element, and an empty list gives `NullPointerException`. The version above handles both.

If you also keep a `tail` reference, `add` at the end becomes `O(1)`.

### Classic linked list problems

```java
static ListNode reverseList(ListNode head) {     // O(n) time, O(1) space
    ListNode previous = null;
    while (head != null) {
        ListNode next = head.next;
        head.next = previous;
        previous = head;
        head = next;
    }
    return previous;
}

static ListNode middle(ListNode head) {          // slow moves 1, fast moves 2
    ListNode slow = head, fast = head;
    while (fast != null && fast.next != null) {
        slow = slow.next;
        fast = fast.next.next;
    }
    return slow;
}

static boolean hasCycle(ListNode head) {         // Floyd's algorithm
    ListNode slow = head, fast = head;
    while (fast != null && fast.next != null) {
        slow = slow.next;
        fast = fast.next.next;
        if (slow == fast) return true;
    }
    return false;
}

static ListNode mergeSorted(ListNode a, ListNode b) {
    ListNode dummy = new ListNode(0), tail = dummy;
    while (a != null && b != null) {
        if (a.data <= b.data) { tail.next = a; a = a.next; }
        else { tail.next = b; b = b.next; }
        tail = tail.next;
    }
    tail.next = (a != null) ? a : b;
    return dummy.next;
}
```

### Other kinds

| Kind | Picture | Advantage |
|---|---|---|
| **Doubly** | `null <- [1] <-> [2] <-> [3] -> null` | Move in both directions, delete a known node in `O(1)` |
| **Circular** | The last node points to the first | Repeating turns, such as players in a game |

Java's `LinkedList` is a doubly linked list:

```java
class DoublyLinkedList {
    static class DNode {
        int data;
        DNode prev, next;
        DNode(int data) { this.data = data; }
    }

    DNode head, tail;

    DNode addLast(int data) {                    // O(1)
        DNode node = new DNode(data);
        if (tail == null) head = tail = node;
        else {
            tail.next = node;
            node.prev = tail;
            tail = node;
        }
        return node;
    }

    void remove(DNode node) {                    // O(1) for a known node
        if (node.prev != null) node.prev.next = node.next;
        else head = node.next;
        if (node.next != null) node.next.prev = node.prev;
        else tail = node.prev;
    }
}
```

In practice `ArrayList` is faster than `LinkedList` for most work, because its elements are close together in memory.

## 16. Stack (lecture)

**LIFO:** Last In, First Out. Like a pile of plates.

```text
push(10) push(30) push(70)        pop() returns 70

   | 70 | <- top                     | 30 | <- top
   | 30 |                            | 10 |
   | 10 |                            +----+
   +----+
```

| Operation | Meaning | Time |
|---|---|---|
| `push(x)` | Put on top | `O(1)` |
| `pop()` | Take from the top | `O(1)` |
| `peek()` | Look at the top | `O(1)` |
| `isEmpty()` | Is it empty? | `O(1)` |

**Overflow:** push on a full stack. **Underflow:** pop from an empty one.

```java
class ArrayStack {
    private final int[] arr;
    private int top = -1;

    ArrayStack(int capacity) { arr = new int[capacity]; }

    void push(int data) {
        if (top == arr.length - 1) throw new RuntimeException("Stack Overflow");
        arr[++top] = data;
    }

    int pop() {
        if (isEmpty()) throw new RuntimeException("Stack Underflow");
        return arr[top--];
    }

    int peek() {
        if (isEmpty()) throw new RuntimeException("Stack is empty");
        return arr[top];
    }

    boolean isEmpty() { return top == -1; }
}
```

**Mistakes in the repo:** `push` checks `top < size`, so the sixth push on a stack of size 5 passes the check and gives `ArrayIndexOutOfBoundsException`. It must be `top < size - 1`. `pop` returns `0` when empty, which looks like real data, so an exception is better. `peek` has no check.

A stack can also be a linked list: push and pop at the head.

### In Java

```java
Deque<Integer> stack = new ArrayDeque<>();
stack.push(10);
stack.push(30);
int top = stack.pop();        // 30
int next = stack.peek();      // 10
```

`java.util.Stack` exists, but it is old. Its own documentation recommends `Deque`.

### Uses

Undo, browser "back", the call stack, checking brackets, DFS.

```java
static boolean validBrackets(String s) {
    Deque<Character> stack = new ArrayDeque<>();
    for (char c : s.toCharArray()) {
        if (c == '(') stack.push(')');
        else if (c == '[') stack.push(']');
        else if (c == '{') stack.push('}');
        else if (stack.isEmpty() || stack.pop() != c) return false;
    }
    return stack.isEmpty();
}
```

**Monotonic stack:** finds the next greater element for every position in `O(n)`:

```java
static int[] nextGreater(int[] nums) {
    int[] result = new int[nums.length];
    Arrays.fill(result, -1);
    Deque<Integer> stack = new ArrayDeque<>();      // indexes that still wait
    for (int i = 0; i < nums.length; i++) {
        while (!stack.isEmpty() && nums[stack.peek()] < nums[i])
            result[stack.pop()] = nums[i];
        stack.push(i);
    }
    return result;
}
```

## 17. Queue (lecture)

**FIFO:** First In, First Out. Like people waiting in a line.

```text
dequeue <- [10][20][5][99] <- enqueue
          front          rear
```

| Operation | Meaning | Time |
|---|---|---|
| `enqueue(x)` | Add at the rear | `O(1)` |
| `dequeue()` | Take from the front | `O(1)` |
| `peek()` | Look at the front | `O(1)` |

### The problem with a simple array

`front` and `rear` only move right. After some calls, `rear` is at the end and the queue looks full, although there is free space at the start.

**In the repo's `QueueCode`:** there is no check for full or empty, so a fifth `enqueue` fails. Also, `int data = arr[front]++;` changes the value in the array. `arr[front]` is meant.

### Circular queue (lecture)

After the last index, continue at 0, using `%`:

```text
index:    0    1    2    3
        [12] [20] [ 5] [99]
         rear front                 12 was added at index 0, which was free
```

```java
class CircularQueue {
    private final int[] arr;
    private int front = 0, size = 0;

    CircularQueue(int capacity) { arr = new int[capacity]; }

    void enqueue(int data) {
        if (size == arr.length) throw new RuntimeException("Queue is full");
        arr[(front + size) % arr.length] = data;
        size++;
    }

    int dequeue() {
        if (size == 0) throw new RuntimeException("Queue is empty");
        int data = arr[front];
        front = (front + 1) % arr.length;
        size--;
        return data;
    }

    int peek() {
        if (size == 0) throw new RuntimeException("Queue is empty");
        return arr[front];
    }

    String show() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < size; i++)
            sb.append(arr[(front + i) % arr.length]).append(' ');
        return sb.toString().trim();
    }
}
```

The repo's circular queue works, but its `show()` loops from `front` to `size`, which prints wrong values after a `dequeue`. The loop above is correct.

### In Java

```java
Queue<Integer> queue = new ArrayDeque<>();
queue.offer(10);              // add
queue.offer(20);
int first = queue.poll();     // 10
int front = queue.peek();     // 20
```

| | Throws an exception | Returns a special value |
|---|---|---|
| Add | `add(x)` | `offer(x)`: `false` |
| Remove | `remove()` | `poll()`: `null` |
| Look | `element()` | `peek()`: `null` |

`ArrayDeque` does not allow `null` elements.

### Kinds of queue

| Kind | Idea | Java |
|---|---|---|
| Simple | FIFO | `ArrayDeque` |
| Circular | Uses the array again | Inside `ArrayDeque` |
| **Deque** | Add and remove at both ends | `ArrayDeque` |
| **Priority queue** | Smallest or largest first | `PriorityQueue` |

**Uses:** printer jobs, tasks waiting for a thread, message systems such as Kafka, BFS.

## 18. Hash Table

Finds a value by its **key** in `O(1)` on average.

```text
"navin" -> hashCode() -> index 2 -> bucket 2: ["navin" = 90] -> ["asha" = 85]
```

A **collision** means that two keys get the same index.

| Solution | Idea |
|---|---|
| **Chaining** | Each bucket holds a list. `HashMap` does this |
| **Open addressing** | Look for the next free place in the array |

| Operation | Average | Worst |
|---|---|---|
| get, put, remove | `O(1)` | `O(n)` in general. For a `HashMap` bucket with many entries, Java 8 and later use a tree, so `O(log n)` for comparable keys |

```java
class SimpleHashMap {
    private static class Entry {
        final String key;
        int value;
        Entry next;
        Entry(String key, int value, Entry next) {
            this.key = key;
            this.value = value;
            this.next = next;
        }
    }

    private final Entry[] buckets = new Entry[16];

    private int index(String key) {
        return (key.hashCode() & 0x7fffffff) % buckets.length;     // hashCode can be negative
    }

    void put(String key, int value) {
        int i = index(key);
        for (Entry e = buckets[i]; e != null; e = e.next) {
            if (e.key.equals(key)) {
                e.value = value;
                return;
            }
        }
        buckets[i] = new Entry(key, value, buckets[i]);
    }

    Integer get(String key) {
        for (Entry e = buckets[index(key)]; e != null; e = e.next)
            if (e.key.equals(key)) return e.value;
        return null;
    }
}
```

The real `HashMap` also makes the array larger when it is 75% full (load factor `0.75`).

**Your own class as a key** needs both `equals()` and `hashCode()`. Equal objects must have the same hash code. Records have both already.

```java
static int[] twoSum(int[] nums, int target) {           // O(n) instead of O(n²)
    Map<Integer, Integer> seen = new HashMap<>();
    for (int i = 0; i < nums.length; i++) {
        Integer j = seen.get(target - nums[i]);
        if (j != null) return new int[]{j, i};
        seen.put(nums[i], i);
    }
    return new int[]{-1, -1};
}

static Map<Character, Integer> countLetters(String s) {
    Map<Character, Integer> count = new HashMap<>();
    for (char c : s.toCharArray()) count.merge(c, 1, Integer::sum);
    return count;
}
```

## 19. Tree

A tree stores data in **levels**: folders, the HTML page, an organisation.

```text
            8          <- root, level 0
          /   \
         7     12      <- level 1
        /        \
       2          15   <- level 2
        \
         5             <- leaf, level 3
```

| Word | Meaning |
|---|---|
| **Root** | Top node |
| **Parent, child** | 8 is the parent of 7 and 12 |
| **Leaf** | Node without children (5 and 15) |
| **Edge** | Connection. `n` nodes have `n - 1` edges |
| **Depth** | Edges from the root to the node |
| **Height** | Edges on the longest path down. Here 3 |
| **Subtree** | A node with everything below it |

| Binary tree type | Meaning |
|---|---|
| **Binary** | At most 2 children for each node |
| **Full** | 0 or 2 children for each node |
| **Complete** | All levels full, the last one filled from the left |
| **Perfect** | All levels completely full: `2^(h+1) - 1` nodes |
| **Balanced** | Height stays near `log n` |

## 20. Binary Search Tree (lecture)

For every node: **left is smaller, right is larger.** So searching works like binary search.

```java
class TreeNode {
    int data;
    TreeNode left, right;

    TreeNode(int data) { this.data = data; }
}

class BST {
    TreeNode root;

    void insert(int data) { root = insert(root, data); }

    private TreeNode insert(TreeNode node, int data) {
        if (node == null) return new TreeNode(data);
        if (data < node.data) node.left = insert(node.left, data);
        else if (data > node.data) node.right = insert(node.right, data);
        return node;                                  // equal: ignore the duplicate
    }

    boolean contains(int data) {
        TreeNode node = root;
        while (node != null) {
            if (data == node.data) return true;
            node = data < node.data ? node.left : node.right;
        }
        return false;
    }

    void delete(int data) { root = delete(root, data); }

    private TreeNode delete(TreeNode node, int data) {
        if (node == null) return null;
        if (data < node.data) node.left = delete(node.left, data);
        else if (data > node.data) node.right = delete(node.right, data);
        else {
            if (node.left == null) return node.right;      // 0 or 1 child
            if (node.right == null) return node.left;
            TreeNode next = node.right;                    // 2 children: smallest on the right
            while (next.left != null) next = next.left;
            node.data = next.data;
            node.right = delete(node.right, next.data);
        }
        return node;
    }
}
```

**Why does `insert` return a node?** The repo writes `root = insertRec(root, data)` too. Java passes a **copy of the reference**, so setting `root` inside the method does not change the field. The new node must be returned and assigned.

| Operation | Average | Worst |
|---|---|---|
| Search, insert, delete | `O(log n)` | `O(n)` |

The worst case is inserting sorted data (1, 2, 3, 4 ...). The tree becomes a line, like a linked list.

## 21. Tree Traversals (lecture)

| Traversal | Order | For the tree in section 19 |
|---|---|---|
| **Inorder** | Left, **Root**, Right | `2 5 7 8 12 15` (**sorted** for a BST) |
| **Preorder** | **Root**, Left, Right | `8 7 2 5 12 15` (copy a tree) |
| **Postorder** | Left, Right, **Root** | `5 2 7 15 12 8` (delete a tree) |
| **Level order** | Level by level | `8 7 12 2 15 5` (BFS) |

```java
static void inorder(TreeNode node, List<Integer> out) {
    if (node == null) return;
    inorder(node.left, out);
    out.add(node.data);
    inorder(node.right, out);
}

static void preorder(TreeNode node, List<Integer> out) {
    if (node == null) return;
    out.add(node.data);
    preorder(node.left, out);
    preorder(node.right, out);
}

static void postorder(TreeNode node, List<Integer> out) {
    if (node == null) return;
    postorder(node.left, out);
    postorder(node.right, out);
    out.add(node.data);
}

static List<Integer> levelOrder(TreeNode root) {
    List<Integer> out = new ArrayList<>();
    Queue<TreeNode> queue = new ArrayDeque<>();
    if (root != null) queue.offer(root);
    while (!queue.isEmpty()) {
        TreeNode node = queue.poll();
        out.add(node.data);
        if (node.left != null) queue.offer(node.left);
        if (node.right != null) queue.offer(node.right);
    }
    return out;
}

static int height(TreeNode node) {                  // in edges, an empty tree is -1
    if (node == null) return -1;
    return 1 + Math.max(height(node.left), height(node.right));
}
```

**Mistake in the repo:** `preorderRec` calls `inorderRec` for its children. It prints `8 2 5 7 12 15` and not the real preorder `8 7 2 5 12 15`. It must call `preorderRec`.

All of them are `O(n)`. The recursive ones use `O(height)` space.

### Balanced trees

They **rotate** nodes after changes, so the height stays `O(log n)`:

| Tree | Idea | Used in |
|---|---|---|
| **AVL** | Heights of both sides differ by at most 1 | Many reads |
| **Red-black** | Nodes are red or black, with rules | `TreeMap`, `TreeSet`, C++ `map` |
| **B-tree, B+ tree** | Many keys in each node | Database indexes |

```text
   1                  2
    \    rotate      / \
     2   ------->   1   3
      \   left
       3
```

```java
TreeMap<Integer, String> map = new TreeMap<>();
map.put(10, "a");
map.put(20, "b");
map.put(30, "c");
Integer ceil = map.ceilingKey(15);      // 20, smallest key >= 15, like lower_bound
Integer higher = map.higherKey(20);     // 30, smallest key > 20, like upper_bound
Integer floor = map.floorKey(15);       // 10, largest key <= 15
```

## 22. Heap and Priority Queue

A **heap** is a complete binary tree, stored in an array:

- **Min heap:** each parent is smaller than or equal to its children. The smallest is on top.
- **Max heap:** the largest is on top.

```text
        1
      /   \          index:  0  1  2  3  4
     3     2         array: [1, 3, 2, 7, 5]
    / \
   7   5             children of i: 2i + 1, 2i + 2     parent: (i - 1) / 2
```

| Operation | Time |
|---|---|
| Look at the top | `O(1)` |
| Add, remove the top | `O(log n)` |
| Build from `n` elements | `O(n)` |

```java
class MinHeap {
    private int[] heap = new int[4];
    private int size = 0;

    void add(int value) {
        if (size == heap.length) heap = Arrays.copyOf(heap, size * 2);
        heap[size] = value;
        int i = size++;
        while (i > 0 && heap[i] < heap[(i - 1) / 2]) {       // move up
            swap(heap, i, (i - 1) / 2);
            i = (i - 1) / 2;
        }
    }

    int poll() {
        if (size == 0) throw new RuntimeException("Heap is empty");
        int min = heap[0];
        heap[0] = heap[--size];
        int i = 0;
        while (true) {                                       // move down
            int smallest = i, left = 2 * i + 1, right = 2 * i + 2;
            if (left < size && heap[left] < heap[smallest]) smallest = left;
            if (right < size && heap[right] < heap[smallest]) smallest = right;
            if (smallest == i) return min;
            swap(heap, i, smallest);
            i = smallest;
        }
    }

    boolean isEmpty() { return size == 0; }
}
```

```java
PriorityQueue<Integer> min = new PriorityQueue<>();
PriorityQueue<Integer> max = new PriorityQueue<>(Collections.reverseOrder());
min.offer(5);
min.offer(1);
int smallest = min.poll();      // 1
```

**Different from C++:** Java's `PriorityQueue` is a **min** heap by default. C++ `priority_queue` is a max heap.

Printing a `PriorityQueue` or looping over it does not give sorted order. Only `poll()` does.

**Top K problem** in `O(n log k)`:

```java
static int kthLargest(int[] nums, int k) {
    PriorityQueue<Integer> heap = new PriorityQueue<>();     // keeps the k largest
    for (int x : nums) {
        heap.offer(x);
        if (heap.size() > k) heap.poll();
    }
    return heap.peek();
}
```

## 23. Trie (Prefix Tree)

Stores words letter by letter. Used for autocomplete. Every operation is `O(length of the word)`.

```java
class Trie {
    private final Trie[] next = new Trie[26];      // only a to z
    private boolean end;

    void insert(String word) {
        Trie node = this;
        for (char c : word.toCharArray()) {
            if (node.next[c - 'a'] == null) node.next[c - 'a'] = new Trie();
            node = node.next[c - 'a'];
        }
        node.end = true;
    }

    private Trie find(String s) {
        Trie node = this;
        for (char c : s.toCharArray()) {
            node = node.next[c - 'a'];
            if (node == null) return null;
        }
        return node;
    }

    boolean contains(String word) {
        Trie node = find(word);
        return node != null && node.end;
    }

    boolean startsWith(String prefix) { return find(prefix) != null; }
}
```

## 24. Union-Find, Fenwick Tree and Segment Tree

### Union-Find (DSU)

Answers "are these two in the same group?" Almost `O(1)` for each call.

```java
class UnionFind {
    private final int[] parent, size;

    UnionFind(int n) {
        parent = new int[n];
        size = new int[n];
        for (int i = 0; i < n; i++) {
            parent[i] = i;
            size[i] = 1;
        }
    }

    int find(int x) {
        while (parent[x] != x) {
            parent[x] = parent[parent[x]];       // path compression
            x = parent[x];
        }
        return x;
    }

    boolean union(int a, int b) {
        a = find(a);
        b = find(b);
        if (a == b) return false;
        if (size[a] < size[b]) { int t = a; a = b; b = t; }
        parent[b] = a;
        size[a] += size[b];
        return true;
    }
}
```

### Fenwick tree (BIT)

Sum of a range and change of one value, both `O(log n)`:

```java
class Fenwick {
    private final long[] tree;

    Fenwick(int n) { tree = new long[n + 1]; }

    void add(int index, long delta) {                      // index from 0
        for (int i = index + 1; i < tree.length; i += i & -i) tree[i] += delta;
    }

    long prefixSum(int count) {                            // sum of the first count values
        long sum = 0;
        for (int i = count; i > 0; i -= i & -i) sum += tree[i];
        return sum;
    }

    long rangeSum(int from, int to) { return prefixSum(to + 1) - prefixSum(from); }
}
```

### Segment tree

Also works for minimum and maximum. Build `O(n)`, query and update `O(log n)`:

```java
class SegmentTreeMin {
    private final int n;
    private final int[] tree;

    SegmentTreeMin(int[] arr) {
        n = arr.length;
        tree = new int[2 * n];
        for (int i = 0; i < n; i++) tree[n + i] = arr[i];
        for (int i = n - 1; i > 0; i--) tree[i] = Math.min(tree[2 * i], tree[2 * i + 1]);
    }

    void update(int index, int value) {
        int i = index + n;
        tree[i] = value;
        for (i /= 2; i > 0; i /= 2) tree[i] = Math.min(tree[2 * i], tree[2 * i + 1]);
    }

    int min(int from, int to) {                            // both included
        int result = Integer.MAX_VALUE;
        for (int l = from + n, r = to + n + 1; l < r; l /= 2, r /= 2) {
            if (l % 2 == 1) result = Math.min(result, tree[l++]);
            if (r % 2 == 1) result = Math.min(result, tree[--r]);
        }
        return result;
    }
}
```

These are common in competitive programming, but rare in Spring Boot work.

## 25. Graph

**Vertices** (nodes) connected by **edges**: cities and roads, friends, web links.

```text
   0 --- 1
   |     |
   2 --- 3 --- 4
```

| Kind | Meaning |
|---|---|
| Undirected / directed | The edge works both ways / only one way |
| Weighted | Each edge has a cost |
| Cyclic / acyclic | Has a cycle / has none |
| **DAG** | Directed acyclic graph, such as Gradle tasks or Git commits |
| Connected | You can reach every vertex from every other one |

A tree is a connected graph without cycles.

| Storage | Space | Is there an edge u-v? | Good for |
|---|---|---|---|
| **Adjacency list** | `O(V + E)` | `O(neighbours)` | Most graphs |
| Adjacency matrix | `O(V²)` | `O(1)` | Small graphs with many edges |

```java
static List<List<Integer>> buildGraph(int n, int[][] edges, boolean directed) {
    List<List<Integer>> graph = new ArrayList<>();
    for (int i = 0; i < n; i++) graph.add(new ArrayList<>());
    for (int[] e : edges) {
        graph.get(e[0]).add(e[1]);
        if (!directed) graph.get(e[1]).add(e[0]);
    }
    return graph;
}
```

## 26. BFS and DFS

| | BFS (Breadth First) | DFS (Depth First) |
|---|---|---|
| Idea | All near vertices first | One path as deep as possible |
| Uses | **Queue** | **Stack** or recursion |
| Good for | **Shortest path without weights** | Cycles, components, all paths |
| Time | `O(V + E)` | `O(V + E)` |
| Space | `O(V)` | `O(V)` |

```java
static int[] bfs(List<List<Integer>> graph, int start) {      // distances from start
    int[] dist = new int[graph.size()];
    Arrays.fill(dist, -1);
    Queue<Integer> queue = new ArrayDeque<>();
    dist[start] = 0;
    queue.offer(start);
    while (!queue.isEmpty()) {
        int u = queue.poll();
        for (int v : graph.get(u)) {
            if (dist[v] == -1) {
                dist[v] = dist[u] + 1;
                queue.offer(v);
            }
        }
    }
    return dist;
}

static void dfs(List<List<Integer>> graph, int u, boolean[] visited, List<Integer> order) {
    visited[u] = true;
    order.add(u);
    for (int v : graph.get(u))
        if (!visited[v]) dfs(graph, v, visited, order);
}

static int countComponents(List<List<Integer>> graph) {
    boolean[] visited = new boolean[graph.size()];
    int count = 0;
    for (int i = 0; i < graph.size(); i++) {
        if (!visited[i]) {
            count++;
            dfs(graph, i, visited, new ArrayList<>());
        }
    }
    return count;
}
```

## 27. Topological Sort

Puts the vertices of a **DAG** in an order where every edge points forward. Example: which Gradle task runs first.

```java
static List<Integer> topologicalSort(List<List<Integer>> graph) {     // Kahn, O(V + E)
    int n = graph.size();
    int[] incoming = new int[n];
    for (List<Integer> list : graph) for (int v : list) incoming[v]++;
    Queue<Integer> queue = new ArrayDeque<>();
    for (int i = 0; i < n; i++) if (incoming[i] == 0) queue.offer(i);
    List<Integer> order = new ArrayList<>();
    while (!queue.isEmpty()) {
        int u = queue.poll();
        order.add(u);
        for (int v : graph.get(u)) if (--incoming[v] == 0) queue.offer(v);
    }
    return order.size() == n ? order : List.of();       // empty means there is a cycle
}
```

## 28. Shortest Paths

| Algorithm | Use | Time |
|---|---|---|
| **BFS** | No weights | `O(V + E)` |
| **Dijkstra** | Weights that are not negative | `O((V + E) log V)` |
| **Bellman-Ford** | Negative weights, finds negative cycles | `O(V × E)` |
| **Floyd-Warshall** | Between **all** pairs, small graphs | `O(V³)` |

An edge is written here as `{from, to, weight}`.

```java
static final long INF = Long.MAX_VALUE / 4;

static long[] dijkstra(int n, int[][] edges, int start) {
    List<List<int[]>> graph = new ArrayList<>();
    for (int i = 0; i < n; i++) graph.add(new ArrayList<>());
    for (int[] e : edges) graph.get(e[0]).add(new int[]{e[1], e[2]});

    long[] dist = new long[n];
    Arrays.fill(dist, INF);
    dist[start] = 0;
    PriorityQueue<long[]> pq = new PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]));
    pq.offer(new long[]{0, start});                     // {distance, vertex}
    while (!pq.isEmpty()) {
        long[] current = pq.poll();
        int u = (int) current[1];
        if (current[0] > dist[u]) continue;             // old entry
        for (int[] edge : graph.get(u)) {
            long next = dist[u] + edge[1];
            if (next < dist[edge[0]]) {
                dist[edge[0]] = next;
                pq.offer(new long[]{next, edge[0]});
            }
        }
    }
    return dist;
}

static long[] bellmanFord(int n, int[][] edges, int start) {       // null: negative cycle
    long[] dist = new long[n];
    Arrays.fill(dist, INF);
    dist[start] = 0;
    for (int round = 1; round <= n; round++) {
        boolean changed = false;
        for (int[] e : edges) {
            if (dist[e[0]] < INF && dist[e[0]] + e[2] < dist[e[1]]) {
                dist[e[1]] = dist[e[0]] + e[2];
                changed = true;
            }
        }
        if (!changed) return dist;
    }
    return null;
}

static void floydWarshall(long[][] d) {                 // d[i][i] = 0, no edge = INF
    int n = d.length;
    for (int k = 0; k < n; k++)
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++)
                if (d[i][k] < INF && d[k][j] < INF)
                    d[i][j] = Math.min(d[i][j], d[i][k] + d[k][j]);
}
```

## 29. Minimum Spanning Tree

Connects all vertices with the smallest total cost. Example: the cheapest cables between cities.

| Algorithm | Idea | Time |
|---|---|---|
| **Kruskal** | Take the cheapest edge that makes no cycle (Union-Find) | `O(E log E)` |
| **Prim** | Grow one tree with a priority queue | `O(E log V)` |

```java
static long kruskal(int n, int[][] edges) {             // for a connected graph
    int[][] sorted = edges.clone();
    Arrays.sort(sorted, (a, b) -> Integer.compare(a[2], b[2]));
    UnionFind uf = new UnionFind(n);
    long total = 0;
    for (int[] e : sorted)
        if (uf.union(e[0], e[1])) total += e[2];
    return total;
}
```

## 30. Two Pointers, Sliding Window and Prefix Sum

These often turn `O(n²)` into `O(n)`.

**Two pointers:** one from each end of a sorted array.

```java
static boolean hasPairWithSum(int[] sorted, int target) {
    int left = 0, right = sorted.length - 1;
    while (left < right) {
        long sum = (long) sorted[left] + sorted[right];
        if (sum == target) return true;
        if (sum < target) left++;
        else right--;
    }
    return false;
}
```

**Sliding window:** move a range over the data and update it, without calculating it again.

```java
static int longestUnique(String s) {           // longest part without repeated letters
    Map<Character, Integer> last = new HashMap<>();
    int best = 0, start = 0;
    for (int i = 0; i < s.length(); i++) {
        Integer previous = last.put(s.charAt(i), i);
        if (previous != null) start = Math.max(start, previous + 1);
        best = Math.max(best, i - start + 1);
    }
    return best;
}
```

**Prefix sum:** calculate once in `O(n)`, then every range sum is `O(1)`.

```java
static long[] prefixSums(int[] nums) {
    long[] prefix = new long[nums.length + 1];
    for (int i = 0; i < nums.length; i++) prefix[i + 1] = prefix[i] + nums[i];
    return prefix;                             // sum of l..r is prefix[r + 1] - prefix[l]
}
```

**Kadane's algorithm:** largest sum of a continuous part, `O(n)`.

```java
static long maxSubarray(int[] nums) {
    long current = nums[0], best = nums[0];
    for (int i = 1; i < nums.length; i++) {
        current = Math.max(nums[i], current + nums[i]);
        best = Math.max(best, current);
    }
    return best;
}
```

## 31. Ways to Design an Algorithm

| Method | Idea | Examples |
|---|---|---|
| **Brute force** | Try everything | Linear search |
| **Divide and conquer** | Split, solve, combine | Merge sort, quick sort |
| **Greedy** | Take the best choice now | Kruskal, Dijkstra |
| **Dynamic programming** | Save the results of smaller problems | Knapsack |
| **Backtracking** | Try, go back if it does not work | N-Queens, Sudoku |

### Greedy

Choose the most meetings that do not overlap: always take the one that **ends first**.

```java
static int maxMeetings(int[][] meetings) {              // {start, end}
    int[][] sorted = meetings.clone();
    Arrays.sort(sorted, (a, b) -> Integer.compare(a[1], b[1]));
    int count = 0;
    long lastEnd = Long.MIN_VALUE;
    for (int[] m : sorted) {
        if (m[0] >= lastEnd) {
            count++;
            lastEnd = m[1];
        }
    }
    return count;
}
```

Greedy is not always right. With coins 1, 3 and 4 for the amount 6, greedy gives 4+1+1 (3 coins), but 3+3 (2 coins) is better. That needs dynamic programming.

### Backtracking

```java
static void subsets(int[] nums, int i, List<Integer> current, List<List<Integer>> out) {
    if (i == nums.length) {
        out.add(new ArrayList<>(current));      // copy, because current changes later
        return;
    }
    subsets(nums, i + 1, current, out);         // without nums[i]
    current.add(nums[i]);
    subsets(nums, i + 1, current, out);         // with nums[i]
    current.remove(current.size() - 1);         // undo
}

static void permutations(int[] nums, int i, List<String> out) {
    if (i == nums.length) {
        out.add(Arrays.toString(nums));
        return;
    }
    for (int j = i; j < nums.length; j++) {
        swap(nums, i, j);
        permutations(nums, i + 1, out);
        swap(nums, i, j);                       // undo
    }
}

static int nQueens(int n, int row, int[] col) {         // number of solutions
    if (row == n) return 1;
    int count = 0;
    for (int c = 0; c < n; c++) {
        boolean safe = true;
        for (int r = 0; r < row; r++)
            if (col[r] == c || Math.abs(col[r] - c) == row - r) safe = false;
        if (safe) {
            col[row] = c;
            count += nQueens(n, row + 1, col);
        }
    }
    return count;
}
```

**Careful:** `list.remove(5)` removes **index** 5. `list.remove(Integer.valueOf(5))` removes the **value** 5.

## 32. Dynamic Programming

Use DP when the same smaller problems come again (**overlapping subproblems**) and the best answer is built from best smaller answers (**optimal substructure**).

```java
static long fibSlow(int n) {                    // O(2^n), repeats work
    return n < 2 ? n : fibSlow(n - 1) + fibSlow(n - 2);
}

static long fibMemo(int n, long[] memo) {       // top-down, memo has size n + 1
    if (n < 2) return n;
    if (memo[n] != 0) return memo[n];
    return memo[n] = fibMemo(n - 1, memo) + fibMemo(n - 2, memo);
}

static long fibLoop(int n) {                    // bottom-up, O(n) time, O(1) space
    long a = 0, b = 1;
    for (int i = 0; i < n; i++) {
        long next = a + b;
        a = b;
        b = next;
    }
    return a;
}
```

| | Memoization | Tabulation |
|---|---|---|
| Direction | Top-down, recursion | Bottom-up, loops |
| Calculates | Only what is needed | All states |
| Risk | `StackOverflowError` | Wrong loop order |

### Classic problems

```java
static int knapsack(int[] weight, int[] value, int capacity) {       // O(n × capacity)
    int[] dp = new int[capacity + 1];
    for (int i = 0; i < weight.length; i++)
        for (int c = capacity; c >= weight[i]; c--)      // backwards: each item only once
            dp[c] = Math.max(dp[c], dp[c - weight[i]] + value[i]);
    return dp[capacity];
}

static int minCoins(int[] coins, int amount) {           // -1 if impossible
    int[] dp = new int[amount + 1];
    Arrays.fill(dp, amount + 1);
    dp[0] = 0;
    for (int a = 1; a <= amount; a++)
        for (int coin : coins)
            if (coin <= a) dp[a] = Math.min(dp[a], dp[a - coin] + 1);
    return dp[amount] > amount ? -1 : dp[amount];
}

static int lcs(String a, String b) {                     // longest common subsequence
    int[][] dp = new int[a.length() + 1][b.length() + 1];
    for (int i = 1; i <= a.length(); i++)
        for (int j = 1; j <= b.length(); j++)
            dp[i][j] = a.charAt(i - 1) == b.charAt(j - 1)
                    ? dp[i - 1][j - 1] + 1
                    : Math.max(dp[i - 1][j], dp[i][j - 1]);
    return dp[a.length()][b.length()];
}

static int editDistance(String a, String b) {            // insert, delete, replace
    int[][] dp = new int[a.length() + 1][b.length() + 1];
    for (int i = 0; i <= a.length(); i++) dp[i][0] = i;
    for (int j = 0; j <= b.length(); j++) dp[0][j] = j;
    for (int i = 1; i <= a.length(); i++)
        for (int j = 1; j <= b.length(); j++)
            dp[i][j] = a.charAt(i - 1) == b.charAt(j - 1)
                    ? dp[i - 1][j - 1]
                    : 1 + Math.min(dp[i - 1][j - 1], Math.min(dp[i - 1][j], dp[i][j - 1]));
    return dp[a.length()][b.length()];
}

static int lis(int[] nums) {                             // longest increasing, O(n log n)
    int[] tails = new int[nums.length];
    int size = 0;
    for (int x : nums) {
        int i = Arrays.binarySearch(tails, 0, size, x);
        if (i < 0) i = -(i + 1);
        tails[i] = x;
        if (i == size) size++;
    }
    return size;
}
```

## 33. Strings

A Java `String` cannot change. `s += c` in a loop copies everything each time, so it is `O(n²)`. Use `StringBuilder`, which is `O(n)`.

| Operation | Time |
|---|---|
| `charAt(i)`, `length()` | `O(1)` |
| `substring`, `equals`, `s + t` | `O(n)` |
| `StringBuilder.append(char)` | Amortized `O(1)` |

```java
static boolean isPalindrome(String s) {
    for (int i = 0, j = s.length() - 1; i < j; i++, j--)
        if (s.charAt(i) != s.charAt(j)) return false;
    return true;
}

static int kmp(String text, String pattern) {           // first index or -1, O(n + m)
    if (pattern.isEmpty()) return 0;
    int[] lps = new int[pattern.length()];              // longest prefix that is also a suffix
    for (int i = 1, k = 0; i < pattern.length(); i++) {
        while (k > 0 && pattern.charAt(i) != pattern.charAt(k)) k = lps[k - 1];
        if (pattern.charAt(i) == pattern.charAt(k)) k++;
        lps[i] = k;
    }
    for (int i = 0, k = 0; i < text.length(); i++) {
        while (k > 0 && text.charAt(i) != pattern.charAt(k)) k = lps[k - 1];
        if (text.charAt(i) == pattern.charAt(k)) k++;
        if (k == pattern.length()) return i - k + 1;
    }
    return -1;
}
```

**Rabin-Karp** finds a pattern with a rolling hash. In normal code use `text.indexOf(pattern)`.

## 34. Numbers and Bits

```java
static long gcd(long a, long b) { return b == 0 ? a : gcd(b, a % b); }      // O(log n)

static long power(long base, long exp, long mod) {      // O(log exp), mod below about 3·10⁹
    long result = 1 % mod;
    base %= mod;
    while (exp > 0) {
        if ((exp & 1) == 1) result = result * base % mod;
        base = base * base % mod;
        exp >>= 1;
    }
    return result;
}

static boolean isPrime(int n) {                         // O(√n)
    if (n < 2) return false;
    for (int i = 2; (long) i * i <= n; i++) if (n % i == 0) return false;
    return true;
}

static boolean[] sieve(int n) {                         // all primes to n, O(n log log n)
    boolean[] prime = new boolean[n + 1];
    for (int i = 2; i <= n; i++) prime[i] = true;
    for (int i = 2; (long) i * i <= n; i++)
        if (prime[i])
            for (int j = i * i; j <= n; j += i) prime[j] = false;
    return prime;
}
```

| Bit trick | Code |
|---|---|
| Is `n` odd? | `(n & 1) == 1` |
| Is bit `i` set? | `(n >> i & 1) == 1` |
| Set bit `i` | `n \| (1 << i)` |
| Clear bit `i` | `n & ~(1 << i)` |
| Flip bit `i` | `n ^ (1 << i)` |
| Power of two? | `n > 0 && (n & (n - 1)) == 0` |
| Count set bits | `Integer.bitCount(n)` |
| The only number without a partner | XOR of all numbers |

In Java `n & 1 == 1` does not compile, because `==` is evaluated first. Write the brackets. For bits from 31 up, use `1L << i`.

## 35. Choosing a Data Structure in Java

| You need | Use | Main costs |
|---|---|---|
| List with index | `ArrayList` | get `O(1)`, add at the end `O(1)`*, insert in the middle `O(n)` |
| Stack or queue | `ArrayDeque` | `O(1)`* |
| Smallest or largest first | `PriorityQueue` | add, poll `O(log n)` |
| Key to value | `HashMap` | `O(1)` average |
| Key to value, sorted | `TreeMap` | `O(log n)` |
| Key to value, in insertion order | `LinkedHashMap` | `O(1)` average |
| No duplicates | `HashSet` | `O(1)` average |
| No duplicates, sorted | `TreeSet` | `O(log n)` |

\* amortized

`ArrayList.contains` is `O(n)`, `HashSet.contains` is `O(1)` on average. Using a list inside a loop for this check is a common reason for slow code.

### From C++ to Java

| C++ | Java |
|---|---|
| `vector<int>` | `ArrayList<Integer>` or `int[]` |
| `stack`, `queue`, `deque` | `ArrayDeque` |
| `priority_queue` (max) | `PriorityQueue` (**min**) |
| `unordered_map`, `unordered_set` | `HashMap`, `HashSet` |
| `map`, `set` | `TreeMap`, `TreeSet` |
| `multiset` | `TreeMap<Integer, Integer>` with counts |
| `lower_bound` on a set | `TreeSet.ceiling(x)` |
| `upper_bound` on a set | `TreeSet.higher(x)` |
| `pair<int, int>` | `record Pair(int a, int b)` or `int[]` |
| `long long` | `long` |
| `sort(a, a + n)` | `Arrays.sort(a)` |
| `reverse(all(v))` | `Collections.reverse(list)` |
| `INT_MAX` | `Integer.MAX_VALUE` |

### Java traps

- Compare `Integer` objects with `equals()`. `==` works only by luck, for small values from a cache (-128 to 127).
- `map.get(key)` returns `null` for a missing key. C++ creates the key. Use `getOrDefault(key, 0)`.
- `int` overflow gives no error. `Math.addExact` throws an exception.
- `int[]` as a `HashMap` key compares the reference, not the content. Use a `List` or a record.
- Reading large input with `Scanner` is slow. Use `BufferedReader` and print with a `StringBuilder`.

```java
static int[] fastRead(Reader in) throws IOException {        // "n", then n numbers
    StreamTokenizer st = new StreamTokenizer(new BufferedReader(in));
    st.nextToken();
    int[] a = new int[(int) st.nval];
    for (int i = 0; i < a.length; i++) {
        st.nextToken();
        a[i] = (int) st.nval;
    }
    return a;
}
```

This one also needs `import java.io.*;`. Call it with `new InputStreamReader(System.in)`. It reads numbers as `double`, so very large `long` values can be wrong.

## 36. How to Solve a Problem

1. Understand the input, the output and the limits.
2. Solve a small example by hand.
3. Write the simple solution first and find its complexity.
4. Ask what work is repeated. Can a map, sorting, two pointers or DP avoid it?
5. Write the code and test edge cases: empty, one element, duplicates, negative, very large.

| Sign in the problem | Try |
|---|---|
| Sorted data | Binary search, two pointers |
| Continuous part of an array | Sliding window, prefix sum, Kadane |
| "Seen before?", counting | `HashMap`, `HashSet` |
| K largest or smallest | Heap |
| Matching brackets, next greater | Stack |
| Fewest steps | BFS |
| Order with dependencies | Topological sort |
| All combinations | Backtracking |
| Number of ways, best value with choices | Dynamic programming |

### Where you meet this in Spring Boot

You will rarely write a sort yourself, but you will choose between `List`, `Set` and `Map` all the time. Database indexes are B+ trees, Kafka topics behave like queues, caches are hash tables, and Maven's dependency tree is a tree.

## Quick Revision

| Term | One line |
|---|---|
| Data structure / algorithm | How data is stored / steps to solve a problem |
| ADT | What you can do, not how |
| Big O | Upper bound for how the steps grow |
| Amortized | Average over many operations |
| Array | `O(1)` by index, `O(n)` insert in the middle |
| Linked list | `O(1)` insert at the head, `O(n)` by index |
| Linear / binary search | `O(n)` / `O(log n)`, sorted data needed |
| Bubble, selection, insertion | `O(n²)` sorts |
| Merge sort | `O(n log n)` always, stable, `O(n)` space |
| Quick sort | `O(n log n)` average, `O(n²)` worst, in place |
| Stable sort | Equal elements keep their order |
| Recursion | Method calls itself, needs a base case |
| Stack / queue | LIFO / FIFO |
| Circular queue | Uses free places again with `%` |
| Hash table | `O(1)` average by key |
| BST | Left smaller, right larger |
| Inorder / preorder / postorder | Root in the middle / first / last |
| Heap | Smallest or largest on top, `O(log n)` add and remove |
| Trie | Tree of letters for prefixes |
| BFS / DFS | Queue, shortest steps / stack, goes deep |
| Topological sort | Order of a DAG |
| Dijkstra | Shortest paths without negative weights |
| Greedy / DP | Best choice now / save smaller results |

## Check Yourself

1. What is the difference between a data structure and an algorithm?
2. What is an ADT? Give an example in Java.
3. What is the complexity of two nested loops, where the second starts at `i + 1`?
4. Why is `ArrayList.add` called amortized `O(1)`?
5. What must be true before you use binary search?
6. Why is `left + (right - left) / 2` better than `(left + right) / 2`?
7. What does the `swapped` variable improve in bubble sort?
8. When is insertion sort a good choice?
9. Which sort is always `O(n log n)` and stable?
10. When is quick sort `O(n²)`?
11. Which two parts does every recursion need?
12. Why can the lecturer's linked list not delete the first element?
13. What is wrong with `if (top < size)` in a stack's `push`?
14. Why is a circular queue better than a simple array queue?
15. What is a collision, and how does `HashMap` handle it?
16. Which traversal of a BST gives sorted values?
17. When does a BST become slow, and what helps?
18. What does Java's `PriorityQueue` return first?
19. Which structure do BFS and DFS use?
20. Which algorithm finds shortest paths with negative weights?
21. When does greedy fail for coins?
22. What is the difference between memoization and tabulation?
23. Why is `s += c` in a loop slow?
24. Which Java class replaces C++ `priority_queue`, `map` and `unordered_map`?

<details>
<summary>Answers</summary>

1. A data structure stores data. An algorithm is the steps that solve a problem with it.
2. It says what operations exist, not how they work. For example `List`.
3. `O(n²)`, about half of `n²` steps.
4. Sometimes it copies the whole array, but this is so rare that the average is constant.
5. The data must be sorted.
6. `left + right` can overflow and become negative.
7. It stops when the array is sorted, so the best case is `O(n)`.
8. For small or almost sorted arrays.
9. Merge sort.
10. When the pivot is always the smallest or largest, for example sorted data with the last element as pivot.
11. A base case and a step towards it.
12. It starts to check at `current.next` and never looks at `head`.
13. At `top == size - 1` it still allows a push, and `arr[++top]` is outside the array.
14. It uses the free places at the start again.
15. Two keys get the same bucket. `HashMap` keeps both in a list, or in a tree when there are many.
16. Inorder.
17. When sorted data is inserted. A balanced tree, such as red-black, helps.
18. The smallest element.
19. BFS a queue, DFS a stack or recursion.
20. Bellman-Ford.
21. For example coins 1, 3, 4 and amount 6: greedy uses 3 coins, the best is 2.
22. Memoization is recursion that saves results. Tabulation fills a table with loops.
23. Each time, the whole string is copied. Use `StringBuilder`.
24. `PriorityQueue` with `Collections.reverseOrder()`, `TreeMap` and `HashMap`.

</details>
