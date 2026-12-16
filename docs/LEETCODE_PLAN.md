# TicketHub: LeetCode Plan (parallel track)

Purpose: the DSA hooks in the project (`LLD_GUIDE.md` section 12) need these patterns to be automatic.
Rule: 2 problems a day, 30 to 45 minutes each. If stuck after 25 minutes, read the approach (not the code), then re-solve from scratch the next day.
Search each problem on leetcode.com by its number or title.

## Day 1 (starts tomorrow)

| # | Problem | Difficulty | Pattern | Link to TicketHub |
|---|---|---|---|---|
| 1 | **Two Sum** | Easy | HashMap complement lookup | Lookup by key in O(1), HashMap internals |
| 49 | **Group Anagrams** | Medium | HashMap with a canonical key | Grouping events by key |

After solving, say aloud: why is HashMap lookup O(1) on average and O(log n) worst case in Java 8+? (treeification)

## Later days (suggested order)

| Day | Problems | Pattern | Used in |
|---|---|---|---|
| 2 | 208 Implement Trie, 3 Longest Substring Without Repeating Characters | Trie, sliding window | Movie autocomplete |
| 3 | 239 Sliding Window Maximum, 560 Subarray Sum Equals K | Sliding window, prefix sum | Adjacent seats, bitset ideas |
| 4 | 146 LRU Cache, 347 Top K Frequent Elements | HashMap + DLL, heap | Local cache, trending movies |
| 5 | 706 Design HashMap, 155 Min Stack | Internals, design | Day 1 HashMap talk |
| 6 | 981 Time Based Key-Value Store, 362 Design Hit Counter (premium, or search "sliding window rate limiter") | Binary search, queue | Rate limiter |
| 7 | 56 Merge Intervals, 253 Meeting Rooms II (premium) | Intervals, sweep line | Show scheduling conflicts |
| 8 | 380 Insert Delete GetRandom O(1), 215 Kth Largest Element | HashMap + array, heap | Sampling, Top-K |
| 9 | 200 Number of Islands, 210 Course Schedule II | Graph BFS/DFS, topological sort | Seat grid, job ordering |
| 10+ | Revisit any you could not solve cleanly | | |

## Tracker

| # | Problem | Solved (date) | Time | Needed hint? | Re-solved? |
|---|---|---|---|---|---|
| 1 | Two Sum | | | | |
| 49 | Group Anagrams | | | | |
