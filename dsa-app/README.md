# AlgoDojo: learn DSA on your phone

An Android app for learning Data Structures and Algorithms, from beginner to advanced.
It works fully offline.

## What's inside

| Tab | What it does |
|---|---|
| **Home** | Greeting, level and XP bar, daily streak, your next roadmap task, "continue learning", a question of the day, topics. |
| **Learn** | 30 algorithms in 9 topics (searching, sorting, array techniques, stack/queue/list/hash, trees, graphs, backtracking, DP, greedy). Search and filter by level. Plus short lessons: Big-O, "how to solve any problem", and a pattern cheat sheet. |
| **Lesson** (per algorithm) | **Learn**: the idea in simple words, a real-life picture, steps, when to use it, tips for solving easily, common mistakes, real-world uses, practice problems. **Animate**: a step-by-step animation (play/pause, step back/forward, speed) with the pseudo-code line and variables highlighted; try your own input. **Code**: Python, C++ and Java. **Quiz**: questions with explanations. |
| **Roadmap** | 10 levels, 85 tasks from Beginner to Advanced. Lessons, quizzes and labs tick themselves; practice problems you tick yourself. |
| **Train** | A real-world lab for every algorithm (for example, Dijkstra on a city map, a stack checking brackets in a code editor, knapsack packing a trek bag) and a **Pattern Drill**: read a real problem and pick the right algorithm. |
| **Profile** | Accounts (several people can use one phone, each with their own password and progress), XP, levels, badges, 4-week activity, light/dark theme, change password, backup/restore code, log out, delete account. |

Accounts are stored on the phone (passwords are saved only as a salted hash). There is no
server, so progress does not sync between phones automatically; use **Profile → Back up
progress** and **Restore** to move it.

## Get the APK

Every push that changes `dsa-app/` runs the **Build AlgoDojo (DSA app) APK** workflow in the
**Actions** tab (~5 minutes). Download the APK from the run's **Artifacts**, or run the workflow
by hand (*Run workflow*) or put `[release]` in the commit message to publish it under **Releases**.
On the phone, open the APK and allow "Install unknown apps" when asked.

## How it's built

- `app/src/main/java/.../MainActivity.kt`: a small Android shell (a WebView).
- `app/src/main/assets/www/`: the whole app in HTML/CSS/JavaScript.
  - `js/gen.js`: animation steps for every algorithm.
  - `js/viz.js`: the animation player and drawings (bars, boxes, trees, graphs, tables, intervals).
  - `js/algos-1.js`, `algos-2.js`, `algos-3.js`: lesson content.
  - `js/roadmap.js`: roadmap levels and concept lessons.
  - `js/store.js`: accounts and progress.
  - `js/app.js`: screens.

To try it in a browser, serve the `www` folder (`python3 -m http.server` inside it) and open it.

To add an algorithm: add a generator in `gen.js` and a lesson with the same `id` in an `algos-*.js` file.
