# CyberBiology — Task Plan

Each task below is written to be run in its **own fresh session/context**.
To start one, open a new session in this repository and say:

> Implement task **T<n>** from `docs/ROADMAP.md`.

Use the model listed on the task:

- **Opus 5.5** (`claude-opus-5-5`) for architecture and design-heavy work.
- **Sonnet 5.5** (`claude-sonnet-5-5`) for regular feature work.
- **Haiku 5.5** (`claude-haiku-5-5`) for small mechanical changes.

Run tasks in dependency order. Tasks that touch the same files (mostly `MainWindow.java`) must not run in parallel.

---

## Status

| ID | Task | Model | Depends on | Status |
|---|---|---|---|---|
| T1 | Simulation core: seeded RNG, long-lived worker, run/pause/step/speed API, EDT-safe UI | Opus 5.5 | — | ☑ |
| T2 | Tests: determinism test + benchmark harness | Sonnet 5.5 | T1 | ☑ |
| T3 | Speed panel + hotkeys (`Space`, `[`, `]`), time-based rendering | Sonnet 5.5 | T1 | ☑ |
| T4 | Legend / map of the squares (colour key + depth zones overlay) | Sonnet 5.5 | T3 | ☑ |
| T5 | World lifecycle: reset / new world, load snapshot into the live world | Sonnet 5.5 | T1 | ☑ |
| T6 | Editing tools: inspect panel, erase, place organic/bot, brush | Sonnet 5.5 | T3, T4 | ☑ |
| T7 | Rule bug fixes (genes 31/49, `botEat`, `goGreen`, clamps) behind a flag | Haiku 5.5 | T2 | ☑ |
| T8 | Organic matter: `LV_ORGANIC_HOLD`, decay, alternate scan order | Sonnet 5.5 | T2, T7 | ☑ |
| T9 | World parameters (config file + dialog) | Sonnet 5.5 | T1 | ☑ |
| T10 | Seasons / day-night sun cycle | Haiku 5.5 | T9 | ☑ |
| T11 | Statistics charts + lineage colouring view | Sonnet 5.5 | T3 | ☑ |
| T12 | Genome editor | Sonnet 5.5 | T6 | ☑ |
| T13 | Performance: replace gene-controller dispatch with a `switch` | Opus 5.5 | T2 | ☑ (ускорения нет, см. T13 notes) |
| T14 | Performance (optional): struct-of-arrays world | Opus 5.5 | T13 | ☑ (×1,5–1,8, см. T14 notes) |
| T15 | JavaFX: decision + spike front end | Opus 5.5 | T1, T3, T6 | ☐ |

Mark a task `☑` in this table when its session finishes, in the same commit as the work.

---

## Rules for every task session

- **Build:** run `./gradlew build` (`gradlew.bat build` on Windows), Java 25 toolchain. It must pass before you commit.
- **Run:** run `./gradlew run`. The first launch shows a settings dialog if `properties.xml` (in the working directory) has no `FileDirectory`.
- **Line endings:** Java sources use **CRLF**. Keep them; do not convert whole files.
- **UI language:** UI strings are **Russian**, so keep new UI text in Russian. Code comments follow the surrounding style (mostly Russian).
- **Scope:** do only your own task. If you find an unrelated bug, add it to the "Backlog" section at the end instead of fixing it.
- **Behaviour changes:** a change to the simulation rules must be behind a flag, or noted in the commit message. Once T2 exists, update the determinism test's expected hash **deliberately** and say why.
- **Performance:** from T2 on, run the benchmark before and after. The task must not be slower on the saved full-world state unless the task says otherwise.
- **Finish:** tick the task in the Status table and commit with a clear message.

### Project map

The base package is `ru.cyberbiology.test`.

| File / package | Role |
|---|---|
| `MainWindow` | Swing main window: menus, status bar, mouse tooltip |
| `World` | Worker thread loop, lifecycle, organic decay queue, recorder hooks; holds `cells` |
| `Cells` | (T14) The world as flat arrays indexed by `y * width + x` plus all bot rules (step, commands). Genome is 64 bytes; up to 16 commands per step |
| `Bot` | (T14) Lightweight handle to one bot (serial number + cell), `IBot` for `gene/*`; state constants and gene tables |
| `BotData` | (T14) Plain bot record for snapshot/recording/dump files |
| `gene/*` | One class per command, registered in `Bot.geneController[64]` |
| `view/AbstractView`, `ViewBasic`, `ViewMultiCell` | Renderers: write pixels into a double-buffered `BufferedImage`. A cell is `World.cellSize()` px (default 3, setting 2..6; E22) |
| `record/v0/*`, `PlayerWindow` | Recording to zipped frames, snapshot, playback window |

---

## T1 — Simulation core

**Model:** Opus 5.5 · **Depends on:** — · **Files:** `World`, `Bot`, `gene/GeneMutate`, `MainWindow`, `PlayerWindow`, new classes in `ru.cyberbiology.test` (or a `core` subpackage)

**Goal:** a clean core API that later tasks build on, without changing the simulation rules.

1. **Seeded RNG.**
   - Add a single RNG owned by the world, e.g. `world.random`, a `SplittableRandom` or `java.util.Random` created from a seed (default: current time; settable).
   - Replace every `Math.random()` (in `Bot` and `gene/GeneMutate`) with it.
2. **Long-lived worker with a state machine:** `RUNNING`, `PAUSED`, plus a pending "step N generations" counter.
   - Public API: `start()`, `pause()`, `resume()`, `togglePause()`, `step(int n)`, `isPaused()`, `setTargetGenerationsPerSecond(double gps)` (`0` or `Double.POSITIVE_INFINITY` = unlimited), `getActualGenerationsPerSecond()`.
   - When paused, the worker blocks (monitor or `LockSupport`) instead of busy-waiting, and it is not recreated on every resume.
   - Pacing: after each generation, wait until `t0 + n / gps`. Re-base `t0`/`n` when the speed changes or after a pause.
3. **Edit queue:** `world.enqueue(Consumer<World> edit)`.
   - The worker applies queued edits between generations.
   - When paused, edits are applied immediately on the worker, which is woken up to do it.
   - This is the only safe way for the UI to modify the world (used by T5, T6).
4. **Thread safety:**
   - `MainWindow.paint()` and `PlayerWindow.paint()` must update labels and call `repaint()` on the EDT (`SwingUtilities.invokeLater`).
   - Rendering into the buffer may stay on the worker thread, between generations.
5. Keep the existing `File` menu (Run/Pause, snapshot, recording, player) working on top of the new API.
6. Do not change rule semantics. Same seed → same result on two runs.

**Done when:**
- Build passes.
- The app runs; pause/resume works repeatedly.
- Two headless runs with the same seed give identical worlds after 5,000 generations (check with a quick throwaway `main` or a test).
- No `Math.random()` is left in `src/main`.

---

## T2 — Determinism test + benchmark harness

**Model:** Sonnet 5.5 · **Depends on:** T1 · **Files:** `build.gradle.kts`, new `src/test/java/...`, optionally a `bench` source set or Gradle task

1. Add JUnit 5 to Gradle.
2. **Determinism test:**
   - Create a world 200×120 with seed 42 and `generateAdam()`.
   - Run 3,000 generations headless, with no window.
   - Hash the world (alive state, health, minerals, genome, position per cell) and assert a fixed expected value.
   - Put a comment next to the expected value explaining how to update it when the rules change on purpose.
3. **Gene unit tests:** a few small worlds that check photosynthesis energy by depth, division at health > 999, death at health < 1, eating organic (+100), and `isRelative` (≤ 1 differing gene).
4. **Benchmark** (`./gradlew bench` or a `main` class under `src/test`):
   - `dump`: run seed S to generation G at 480×250 and save the world to a file.
   - `run`: load the file and time K generations, with rendering every 10 generations through `ViewBasic`.
   - Print generations/s and object counts.
   - Note: free-running worlds differ about 7× in speed depending on the ecosystem, so **only** compare runs from the same dump.
5. Document the commands at the top of the test/bench class.

**Done when:** `./gradlew test` passes, and the benchmark command runs and prints results. Record the baseline numbers in the commit message.

---

## T3 — Speed panel and hotkeys

**Model:** Sonnet 5.5 · **Depends on:** T1 · **Files:** `MainWindow`, `World` (render pacing)

**Goal:** a toolbar panel for controlling the simulation speed, plus keyboard control.

1. Add a toolbar (`JToolBar`) under the menu bar with:
   - a **Pause/Resume** toggle button;
   - a **Step** button (one generation, enabled only while paused);
   - a group of speed toggle buttons: **×1**, **×2**, **×4**, **×8**, **×16**, **×32**, **«Макс»** (unlimited; see "T3 notes", the ladder was extended after T3). Exactly one is selected at a time (`ButtonGroup`);
   - a label with the **actual** generations/s, which may be lower than the target on a full world.
2. **Speed semantics:**
   - ×1 = `BASE_GPS` generations per second. Make it a named constant, default **60**, and put it in `properties.xml` if T9 is already done.
   - ×N = `N × BASE_GPS` target.
   - If the simulation can't reach the target, it simply runs as fast as it can; the label shows the real number.
3. **Hotkeys**, working regardless of which component has focus (use `InputMap`/`ActionMap` on the root pane with `WHEN_IN_FOCUSED_WINDOW`):
   - `Space`: pause/resume.
   - `]`: faster, i.e. next speed step, up to «Макс».
   - `[`: slower, i.e. previous speed step, down to ×1.
   - Keep the toolbar buttons in sync with keyboard changes and vice versa.
4. **Time-based rendering:**
   - Replace "paint every 10 generations" with "paint when at least ~33 ms have passed since the last frame", checked after each generation.
   - Also paint once on pause and once after each step.
   - At ×1 the user should see smooth motion; at ×16 rendering must not dominate the CPU.
5. The status bar keeps showing generation, population and organic counts.
6. The menu item «Запустить/Пауза» stays consistent with the toolbar.

**Done when:**
- All seven speeds can be selected with the mouse and with `[`/`]`.
- `Space` pauses and resumes; Step advances exactly one generation.
- The actual gen/s label updates.
- On an empty or young world, ×1 is visibly slow and ×16 is visibly fast.
- Build passes; the benchmark from T2 is not slower.

---

## T4 — Legend / map of the squares

**Model:** Sonnet 5.5 · **Depends on:** T3 (shares the window layout) · **Files:** `MainWindow`, `view/*`, new `LegendPanel`

**Goal:** make it obvious what each coloured square on the map means.

1. Add a **legend panel** on the right side of the window. It can be collapsed, with a toolbar toggle «Легенда».
2. Each entry shows a sample 4×4 square drawn exactly like the renderer draws it, enlarged (e.g. ×4) so it is visible, and a short Russian description. Entries for `ViewBasic`:
   - **Empty cell:** white.
   - **Organic matter (dead bot):** light grey `#C8C8C8`. Explain that it sinks down.
   - **Living bot:** black outline (top/left edge) with a coloured fill. The fill shows how the bot gets energy:
     - more **red**: eats other bots or organic matter (predator);
     - more **green**: photosynthesis;
     - more **blue**: converts minerals to energy.
   - Explain that the green and blue are darkened as the bot accumulates energy and minerals. Read `AbstractView.botColor` for the exact formula.
3. The legend must **change with the selected view**:
   - For `ViewMultiCell`: magenta = cell in a multicellular chain (has a previous link, or both links); black fill = chain end that has only a next link; normal colours = single-celled bot.
   - Let each view describe its own legend. Add a method to `IView`, e.g. `List<LegendEntry> getLegend()`, so that new views (T11) provide their own.
4. **Zones overlay** on the map, toggleable from the toolbar, «Зоны»:
   - Draw thin translucent horizontal guide lines and labels for the zones the rules use:
     - sunlight: energy from photosynthesis is `11 − 15·y/height` (+ mineral bonus), so draw the line where it drops to zero;
     - mineral accumulation starts below `height/2`, increases below `4/6·height` and again below `5/6·height`.
   - Draw it on top of the rendered buffer, in the panel's `paint`, not inside the simulation.
   - Add short explanations of the zones in the legend panel.
5. Optional, if cheap: highlight the cell under the mouse cursor with a 1-px outline, and show its coordinates in the status bar.

**Done when:**
- The legend is visible and correct for both views and switches with the view.
- The zones overlay matches the formulas in `Bot.botEatSun` and `Bot.step`.
- Build passes.

---

## T5 — World lifecycle: reset and load

**Model:** Sonnet 5.5 · **Depends on:** T1 · **Files:** `MainWindow`, `World`, `record/v0/*`

1. Add a menu item **«Новый мир»**: stop, recreate the world sized to the panel, call `generateAdam()`, and repaint. Optionally ask for a seed (blank = random).
2. Add a menu item **«Загрузить снимок в мир»**: open a file chooser for `*.frame.cb.zip`, load it into the **live** world (not the player), call `restoreLinks()`, and stay paused.
   - Reuse the reading code from `PlaybackManager`, extracting a shared reader instead of copying it.
   - Handle a world size that differs from the snapshot: resize the world to the snapshot.
3. ~~Snapshot saving (`makeSnapShot`) should work while running, by going through the T1 edit queue so it is consistent.~~ Done in T1: `world.enqueueRead(World::makeSnapShot)`, no pause needed.
4. Fix the hard-coded Windows/macOS-specific paths and dead commented code in these menus, if you touch them. (T1 removed the dead save/delete-record menu code in `MainWindow`; `PlayerWindow` still has some.)

**Done when:** you can save a snapshot, start a new world, load the snapshot back, and continue the simulation from it.

---

## T6 — Editing tools

**Model:** Sonnet 5.5 · **Depends on:** T3, T4 · **Files:** `MainWindow`, new `tools` package, `World`

1. Add a **tool palette** (toolbar group or side panel) with these tools:
   - **Осмотр (Inspect):** clicking a cell selects it; a side panel shows live data that updates on each repaint:
     - alive state, health, minerals, direction, colour, chain links;
     - the decoded genome, using `IBotGeneController.getDescription`;
     - the current command pointer (`adr`) highlighted.
     - This replaces the current tooltip.
   - **Ластик (Erase):** removes a bot or organic matter under the brush. Use `Bot.deleteBot` so multicellular links are cleaned up.
   - **Органика:** places organic matter on empty cells.
   - **Бот:** places a bot with a preset genome:
     - «Адам» (all 25 = photosynthesis, like `World.generateAdam`);
     - «Хищник» (a simple eat/move loop);
     - «Случайный»;
     - «Из буфера» (see copy below).
   - **Копировать геном:** clicking a bot copies its genome into the tool's buffer.
2. **Brush size:** 1, 3, 5, 9 cells. Drag to paint (`mouseDragged`).
3. All modifications go through `world.enqueue(...)` from T1, never directly from the EDT.
4. Mouse → cell mapping: `cellX = mouseX / BOTW`, `cellY = mouseY / BOTH`.
   - ~~The current code uses `(x-2)/BOTW`; check which one is right against the renderer and fix it.~~ Fixed in T1: `x/BOTW` matches `AbstractView`.
   - ~~Ignore clicks outside the world.~~ Done in T1 for the tooltip.
   - Read bot data on the worker with `world.enqueueRead(...)` and show it with `SwingUtilities.invokeLater` (see `MainWindow.CustomListener`).
5. The tools work both while paused and while running.

**Done when:** each tool works while paused and at ×16 speed without exceptions, and the inspector shows a correct genome.

---

## T7 — Rule bug fixes

**Model:** Haiku 5.5 · **Depends on:** T2 · **Files:** `Bot`, `gene/*`, the determinism test

Put all changes behind one flag, `World.fixedRules` (default **true**). With the flag off, the old behaviour is reproduced exactly.

1. Register the existing but unused genes:
   - `geneController[31] = new GeneLookAbsoluteDirection()`
   - `geneController[49] = new GeneAttack()`
2. `botEat`, branch where the victim has more minerals:
   - The victim's minerals are reduced twice (`min1 = min1 - min0`, then `mineral = min1 - min0`). Subtract only once.
   - Clamp minerals and health at ≥ 0.
3. `goGreen`: the overflow check uses `bot.c_green + num > 255` after `num` has already been added. Clamp `c_green` to 255 properly.
4. `botEat` uses `goRed(this, ...)` while the method is written for the `bot` parameter. Make it consistent; it's the same object today.
5. Update the determinism test hash deliberately and explain the change in the commit.

**Done when:** tests pass with the new hash, the old hash is reproducible with `fixedRules = false`, and build passes.

---

## T8 — Organic matter lifecycle and scan order

**Model:** Sonnet 5.5 · **Depends on:** T2, T7 · **Files:** `Bot`, `World`, tests

This is where most of the late-game slowdown comes from: the world fills up with organic matter that never goes away.

1. **`LV_ORGANIC_HOLD`:**
   - When sinking organic matter is blocked (the move returns anything except "empty"), switch it to `HOLD`.
   - `HOLD` organic matter is not processed each generation.
   - It goes back to `SINK` when the cell below becomes empty. Cheap check: when a cell is emptied, wake the organic matter directly above it.
2. **Decay:** organic matter disappears after `organicLifetime` generations. Default: off (0 = infinite), configurable (T9 if available, otherwise a constant).
   - Optionally, when it decays it adds minerals to the bot or soil below; document what you choose.
3. **Scan-order alternation** (flag, default off): alternate the x direction every generation to reduce the bias where the left/top cells always act first.
4. Benchmark on the full-world dump before and after; report the numbers.
5. Update the determinism hash deliberately.

**Done when:** a full world with a lot of organic matter is measurably faster with `HOLD`, and decay/scan order can be switched on and off.

---

## T9 — World parameters

**Model:** Sonnet 5.5 · **Depends on:** T1 · **Files:** `util/ProjectProperties`, new `WorldParams`, `Bot`, `MainWindow`

1. Move the magic numbers into a `WorldParams` object, with the current values as defaults:
   - energy cost per step (3);
   - division threshold (999) and cost (150);
   - mutation chance on birth (0.25);
   - kinship threshold (1 differing gene);
   - sun formula constants (11, 15);
   - mineral depth bands (1/2, 4/6, 5/6) and the mineral cap (999);
   - energy from eating organic matter (100);
   - mineral→energy rate (4) and its per-step cap (100);
   - `BASE_GPS` (T3);
   - organic lifetime (T8).
2. Load and save them in `properties.xml`, and edit them in a «Параметры мира» dialog.
   - Parameters that can only apply to a new world (size) say so.
3. Defaults must reproduce the current behaviour exactly: the determinism test must not change.

**Done when:** parameters can be edited, persist across restarts, and change the simulation visibly (e.g. the division threshold).

---

## T10 — Seasons / day-night cycle

**Model:** Haiku 5.5 · **Depends on:** T9 · **Files:** `Bot` (`botEatSun`, `isHealthGrow`), `WorldParams`

1. Add an optional periodic sun multiplier: `sun(t) = 1 + A·sin(2π·t/period)`.
   - Parameters: amplitude, period in generations, on/off (default off).
   - Apply it in `botEatSun` and in the same way in `isHealthGrow`, where the code has `SEZON` placeholders.
2. Show the current season or sun level in the status bar when it is on.

**Done when:** with the flag on, the population visibly oscillates; with it off, the determinism test is unchanged.

---

## T11 — Statistics and lineage colouring

**Model:** Sonnet 5.5 · **Depends on:** T3 · **Files:** new `stats` package, `view/*`, `MainWindow`

1. Collect per-frame statistics on the worker:
   - population;
   - organic matter;
   - average health and minerals;
   - number of distinct genomes;
   - share of predators, photosynthesizers and mineral users (by dominant colour channel).
   - Keep a ring buffer of about 2,000 samples.
2. Add a «Статистика» window or panel with simple line charts, drawn with Java2D (no new dependencies), and a CSV export.
3. Add a **lineage view** (`ViewLineage`): colour bots by a hash of their genome, so related clones look alike.
   - It provides its own legend entries (T4 interface).

**Done when:** the charts update live, the CSV exports, and the new view is in the «Вид» menu with a legend.

---

## T12 — Genome editor

**Model:** Sonnet 5.5 · **Depends on:** T6 · **Files:** new `GenomeEditor` dialog, `tools`

1. A dialog that shows the 64 genome cells as a grid.
   - Each cell shows the number and the command name, using the `getDescription` texts.
   - Numbers that don't map to a command are unconditional jumps; show them as «переход +N».
2. Edit a cell by picking a command from a list or by typing a number 0–63.
3. Open the editor from the inspector («Редактировать геном»), applying the change to the bot through the edit queue, or for the «Бот» tool's genome buffer.
4. Save and load genomes as small text files.

**Done when:** you can edit a living bot's genome and place bots with a custom genome.

---

## T13 — Performance: gene dispatch

**Model:** Opus 5.5 · **Depends on:** T2 · **Files:** `Bot`, `gene/*`

1. Profile with JFR on the full-world dump: run `java -XX:StartFlightRecording=...`, then `jfr print --events jdk.ExecutionSample`.
2. Replace the per-command `geneController[command].onGene(this)` interface call in `Bot.step()` with a `switch` over the command, with direct method calls.
   - Keep the `gene/*` classes for `getDescription`, because the inspector, editor and tooltip use it.
   - Make sure the behaviour is identical: the determinism test must not change.
3. Other cheap wins found while profiling are fine, as long as the semantics are the same.

**Done when:** the determinism test is unchanged and the benchmark is faster on the full-world dump. Report before/after numbers in the commit.

---

## T14 — Performance (optional): struct-of-arrays world

**Model:** Opus 5.5 · **Depends on:** T13 · **Files:** everything that touches `Bot` fields

Only do this if full worlds are still too slow after T8 and T13.

1. Store the world as flat arrays indexed by cell (`alive[]`, `health[]`, `mineral[]`, `genome[cells*64]`, …) instead of `Bot` objects. Moving a bot then means copying its data.
2. Keep an `IBot`-like facade for the UI, the inspector and the recorder.
3. The expected gain is 3–5× on full worlds, because the data becomes cache-friendly.
4. Write a design note in this file before starting, because it touches every subsystem.

**Done when:** the determinism test is unchanged (or an equivalence check against the old implementation passes) and there is a large measured speed-up.

### T14 design note (записано до начала работ)

- **Хранилище - `Cells`** (новый класс, один на размер мира; `World.setSize` создает новый). Клетка `c = y * width + x` (по строкам: обход мира идет строками, поэтому память читается подряд). Массивы: `alive` (byte; **0 = пусто**, это и есть прежний `LV_FREE` «место свободно»), `health`, `mineral`, `red/green/blue` (int), `adr`, `direction` (byte), `mind` (byte, `size * 64`, геном клетки `c` с `c << 6`), `mprev/mnext` (номер клетки соседа по цепочке или -1), `lastStep`, `organicSince`, `serial` (int).
- **Правила** (весь код `Bot.step`, команды, еда, деление, цвета) переезжают в `Cells` и работают с номером клетки. Порядок действий и обращений к генератору случайных чисел переносится один в один. «Текущий бот» хода - поля `cur/curX/curY`; переместиться может только он сам (шаг, тонущая органика), поэтому `moveBot` обновляет их.
- **Перемещение = копирование** данных клетки (поля + 64 байта генома) и очистка старой. Связанные клетки многоклеточного не перемещаются (шаг разрешен только одноклеточным, органика без связей), поэтому номера клеток в `mprev/mnext` остаются верными; на всякий случай `moveBot` поправляет обратные ссылки соседей.
- **`serial`** - уникальный номер бота (растет у мира и не сбрасывается при новом мире). Нужен вместо прежнего «тот же объект»: инспектор следит за ботом, редактор генома применяет геном к «тому же» боту, очередь исчезновения органики (T8) проверяет, что органика еще на месте.
- **Фасад `Bot`** - легкая ссылка (мир + `serial` + подсказка-клетка) с геттерами/сеттерами и `IBot` (для классов `gene/*`: их `onGene` остается эталоном в `BotDispatchTest`). Если бот сместился, ссылка находит его по `serial` (сначала соседние клетки, потом весь мир); исчез - `exists() == false`. В горячем пути фасад не участвует.
- **`BotData`** - простая запись бота (прежние поля `Bot`) для файлов: чтение снимков/записей, дамп бенчмарка. `World.setBots(list)` раскладывает их по клеткам и восстанавливает связи; связь сохраняется, только если сосед - живой бот и ссылается обратно (при обычной работе связи всегда взаимные; невзаимные бывают только в испорченном файле, и прежняя «ссылка на объект» там вела себя непредсказуемо).
- **Потребители** (отрисовка, статистика, запись, снимок, инспектор, инструменты, проигрыватель) читают массивы `world.cells` напрямую по строкам.
- **Проверка эквивалентности:** `GoldenHashTest` - хеши, снятые на прежней реализации до переделки (умолчания, прежние правила, правки инструментами, исчезновение органики, чередование обхода, без HOLD, сезоны и другие параметры, дамп бенчмарка); плюс неизменные хеши `DeterminismTest` и конца бенча.

---

## T15 — JavaFX: decision and spike

**Model:** Opus 5.5 · **Depends on:** T1, T3, T6 · **Files:** new `fx` source set or module only; do not remove Swing

**Background:**

- Pros of JavaFX:
  - zoom/pan via transforms;
  - built-in charts;
  - property binding for toolbars;
  - better HiDPI support;
  - `PixelBuffer` + `WritableImage` fits the current pixel renderer.
- Cons:
  - not bundled with the JDK, so it needs the OpenJFX Gradle plugin and per-platform native jars, and packaging becomes platform-specific;
  - full rewrite of `MainWindow` and `PlayerWindow`;
  - no simulation speed-up, since rendering is already ~2 ms per frame on a full world.

**Steps:**

1. After T1/T3/T6, the core is UI-independent. Build a minimal JavaFX front end in a separate source set:
   - the map, rendered from the same pixel buffer;
   - the speed toolbar and hotkeys;
   - zoom/pan with the mouse wheel and drag.
2. Compare effort, look and packaging, then write a recommendation (keep Swing, or switch) at the end of this file.

**Done when:** the spike runs with `./gradlew runFx` (or similar), and the recommendation is written down. The Swing app is untouched.

---

## T1 notes (API for later tasks)

- `World(win, w, h, seed)`, `setSeed`/`getSeed`, `getRandom()` (`SplittableRandom`, worker thread only). The seed is shown in the status bar.
- `start()`/`resume()`, `pause()`, `togglePause()`, `isPaused()`, `step(n)` (only while paused; runs unpaced), `setTargetGenerationsPerSecond(gps)` (default unlimited), `getActualGenerationsPerSecond()` (0 while paused, measured over ~0.5 s).
- `enqueue(edit)` modifies the world and triggers a repaint; `enqueueRead(reader)` is for read-only work (snapshot, tooltip) and does not repaint; `requestPaint()` repaints (e.g. after a view change).
- `runHeadless(n)` runs n generations synchronously on the caller thread, for a world whose worker was never started (tests, benchmark). `window` may be `null`.
- An exception inside a generation is printed and pauses the world; an exception inside an edit is printed and skipped.
- Determinism checked: two headless runs with seed 42 at 200×120 give the same hash after 5,000 generations, and a run driven by the worker (steps + many run/pause toggles) matches a headless run with the same number of generations.

## T3 notes

- `World.BASE_GPS` (60) is the ×1 speed; `MainWindow.SPEEDS = {1,2,4,8,16,32,SPEED_MAX}` (`SPEED_MAX = 0` = unlimited). The chosen speed lives in `MainWindow.speedIndex` (works before the world exists) and is applied to the world in `ensureWorld()`/`setSpeed()`. T9 should move `BASE_GPS` into the parameters. **TODO (left by T9):** `BASE_GPS` and the speed constants were NOT moved into `WorldParams`; add a `baseGps` entry to `WorldParams.SPECS` (it then gets file persistence and the dialog row for free).
- **Speed ladder (T3b).** Buttons: ×1 (60 gen/s), ×2, ×4, ×8, ×16 (960 gen/s, default, tooltip «как старая стандартная» - about the pre-T1 speed on a typical growing world), ×32 and «Макс» (= `setTargetGenerationsPerSecond(Infinity)`, tooltip «без ограничения — как в оригинале», the real original behaviour: pre-T1 ran unthrottled, ~450 gen/s on a full 480x250 world). `[`/`]` step through all 7 positions (clamped). Logic is in static `MainWindow.speedGps/speedLabel/speedTooltip` and covered by `SpeedLadderTest`.
- **Space** acts once per physical press: auto-repeat is ignored via the `spaceDown` flag (set on key-press, cleared on key-release binding and when the window loses focus).
- `MainWindow.refreshControls()` is the single place that syncs the toolbar, hotkeys and the «Запустить/Пауза» menu item with the world state (called from actions and from every `paint()`, so a world paused by an exception is reflected too).
- Frames: `World.FRAME_INTERVAL_NANOS` = 30 ms, checked after each generation; plus one paint on pause and after steps. Hotkeys are bound to key codes (`VK_SPACE`, `VK_OPEN/CLOSE_BRACKET`), so they work in the Russian layout; toolbar buttons are non-focusable so Space never "presses" a button.
- New toolbar sits in `BorderLayout.NORTH`; T4 adds its «Легенда»/«Зоны» toggles there.

## T9 notes

- `WorldParams` (mutable POD with public fields, UI-independent): defaults reproduce the old rules exactly (determinism hash and bench dump/run hashes unchanged). `WorldParams.SPECS` is the single list of parameters (key, Russian label, bounds, getter/setter); file load/store, clamping, copy and the dialog are all generated from it. **To add a parameter: add the field + one `SPECS` entry + use it in `Bot`.**
- `world.params` is read by `Bot` (once per step into a local `final WorldParams p`). Never mutate `world.params` in place: from the UI use `world.enqueue(w -> w.setParams(copy))` (applied between generations, `setParams` stores a clamped copy). Headless worlds (`window == null`) use `WorldParams.defaults()`; a world with a window loads `world.*` keys from `properties.xml` in its constructor (so T5's «Новый мир» gets the saved parameters automatically).
- Dialog: `WorldParamsDialog`, File menu → «Параметры мира...». OK saves to `properties.xml` and applies to the live world; «По умолчанию» refills the fields.
- Parameters included: step cost, division threshold/cost, mutation chance, kinship max diff, sun base/slope, three mineral depth bands (fractions as numerator/denominator, `height / den * num`, kept as integer division on purpose: `height/2` and `height/6*3` differ), mineral gain per band and cap, organic energy, prey base energy, eat cost, mineral→energy rate and per-command cap. `isHealthGrow` uses `sunBase - 1` and `sunSlope`, keeping the old 10-vs-11 oddity (T7 owns it).
- NOT included: `BASE_GPS` (see T3 notes), season parameters (added in T10), world size (it is derived from the window size when the world is created, there is no size setting yet; T5 may add one).
- Bench (same dump, 2000 gens, best of 7, loaded machine): before 581.6 gen/s, after 589.4 gen/s; end-of-run hash `0x26dab7d5a1c1e75e` identical before and after; dump hash `0x83d6acb9fe58dd3b` identical.

## T4 notes

- `IView.getLegend()` is a `default` method returning `List<LegendEntry>` (`prototype.view.LegendEntry`, a record: `cell(rgb,title,text)`, `bot(rgb,title,text)` = square with black top/left outline, `note(title,text)` = text only). `AbstractView` has helpers `commonLegend()` (empty/organic) and `botColorLegend()`; a new view (T11) overrides `getLegend()` and the panel picks it up on `MainWindow.setView`. `AbstractView.botColor(r,g,b,health,mineral)` is the colour formula by plain numbers, used for the legend samples.
- New classes in `view/`: `LegendPanel` (right side, `BorderLayout.EAST`, toggle «Легенда»), `MapOverlay` (zones + mouse-cell outline, drawn in the `paintPanel.paint` after the buffer; toggle «Зоны»), `Zones` (pure formulas mirroring `Bot.botEatSun` / `Bot.step`; `ZonesTest` checks them against a real `Bot` for many world heights). **If T9/T10 change the sun or mineral formulas, update `Zones` and the zone texts in `LegendPanel.zoneRows()`.**
- `MainWindow` hook-up is one method, `installLegend(Container)` (called once in the constructor), plus one line in `paintPanel.paint` and one in `setView`. The cell coordinates under the cursor are shown at the right end of the toolbar (the status bar is already too wide for 1366 px screens).
- Zones drawn: sun reaches zero at `ceil((11+t)·h/15)` for mineral tiers t=0/1/2 (solid/dashed), minerals +1/+2/+3 per turn at `h/2`, `h/6·4`, `h/6·5` (integer division, as in the code).

## T5 notes

- Menu «File»: «Новый мир» (asks for a seed, blank = random; world sized to the panel, one Adam) and «Загрузить снимок в мир» (`*.frame.cb.zip`). Both pause the world, go through `world.enqueue` and replace the content of the **same** `World` object in place (`World.resetWorld(w, h, seed)`, `World.applySnapshot(snapshot, seed)` / `loadSnapshot(file, seed)`), so the worker, `MainWindow.world`, speed and toolbar survive. If a recording is running the user is asked to stop and save it first.
- `record/v0/SnapshotReader` is the shared reader (`readHeader`, `readFrame`, `readSnapshot`); `PlaybackManager` uses it too. `readSnapshot` reads and validates the whole file before the world is touched, so a bad file leaves the world as it was. `RecordManager.writeSnapshot(File)` is the matching writer and works without a window (tests).
- After a snapshot load the generation counter is 0 and the seed is new (the RNG state is not in the file). The seed label is refreshed on every frame.
- Errors: `IWorld.reportError(msg)` -> `IWindow.showError(msg)` (`MainWindow` shows a dialog and prints to stderr; any thread). Used by `RecordManager.save/makeSnapShot` and by the load action. `World.getProperties()` is still `null` without a window; `RecordManager` now handles that (uses the current directory).
- `World.runWorker`: when an edit that was applied in this iteration paused the world, the already-decided generation is skipped (otherwise "pause + load" ran one extra generation). Covered by `SnapshotTest.loadIntoRunningWorldStaysAtSnapshot`.

## T11 notes

- Package `ru.cyberbiology.test.stats`: `StatsCollector` (ring buffer of 2000 `StatsSample`), `StatsWindow` («Вид» → «Статистика…», four `LineChart`s, CSV export via `StatsCsv`), `GenomeHash` (64-bit genome hash, shared by the distinct-genome count and `ViewLineage`).
- Collection runs on the world worker from `MainWindow.paint()` (`stats.onFrame(world, paused)`): one pass over the matrix per frame, at most every 200 ms while running, every repaint while paused (same generation replaces the last sample). History is cleared when the world object changes or the generation goes backwards (T5 «Новый мир»/load). The generation hot path is untouched; cost ≈ 0.8 ms per sample on the full-world dump (`gradlew bench --args="run"` prints it).
- Predator / photosynthesizer / mineral share = dominant colour channel (ties: green, then red).
- `ViewLineage` colours bots by genome hash (identical genome = identical colour; a mutant gets an unrelated colour). TODO after T4 is merged: replace `ViewLineage.getLegendDescription()` with `IView.getLegend()`.

## T7 notes

- `World.fixedRules` (default `true`, not in `WorldParams`: it is not a numeric rule parameter and a boolean row would need dialog support). `Bot.step()` reads it once per step and picks the gene table: `Bot.geneController` (with 31 and 49) or `Bot.geneControllerOld`. `botEat`, `goGreen` read the flag at their call. With the flag off the old hash `0x9213a57715eeab3b` is reproduced (`DeterminismTest.oldRulesReproducedWithFlagOff`); with it on, the hash is `0x14a3375a2525de11`.
- The victim's double mineral subtraction in `botEat` was a dead write: the victim's minerals are set again on the last line of the same branch, so the result never differed. The fix changes only the write itself. The backlog claim that victim minerals can go negative is not reachable from that code (checked by reading, not by a run): with health ≥ 0 the final value is positive, and a negative health makes it larger.
- Not changed on purpose: `isHealthGrow` (10) vs `botEatSun` (11) belongs to T10 (seasons). Eating at `health ≤ 0` (the bot still eats after its health went negative in the same step) is still in the backlog: the health clamp only stops negative numbers, not the eat itself.
- The inspector / playback tooltips (`MainWindow`, `PlayerWindow`) read `Bot.geneController`, so they describe 31 and 49 even when the flag is off.

## T10 notes

- Parameters in `WorldParams` (dialog rows «Сезоны: ...»): `seasons` (0/1, default 0 = off), `seasonAmplitude` (0..1, default 0,5), `seasonPeriod` (generations, default 2000). The on/off switch is a 0/1 spinner in the dialog.
- `WorldParams.sunScale(t) = 1 + A*sin(2*pi*(t mod period)/period)` is computed once per generation in `World.doGeneration` (field `World.sunScale`, 1.0 when seasons are off). `Bot.botEatSun` and `Bot.isHealthGrow` multiply only the solar part `sunBase - slope*y/h`; the mineral bonus `t` and the multicell bonus `a` are not scaled.
- With seasons off `sunScale` is exactly 1.0 and the bot takes the old integer path (`if (world.sunScale != 1.0)`), so the determinism hash and the bench hash `0x26dab7d5a1c1e75e` are unchanged. `SeasonsTest` checks the off case with a non-default amplitude/period too.
- Status bar: «Солнце: N%» (N = 100·sun(t)) is shown only when seasons are on (`MainWindow.sunLabel`, set in `paint()`).
- Headless population, 200×120, seed 42, one Adam, 6000 generations, A=0,5, period 2000. Off: 1 → 359, growing smoothly. On: during the dim half of each cycle (sun 0,52–0,71) growth stalls or reverses (1200→1800: 32→32, 3000→3400: 103→100), during the bright half it speeds up (4000→4200: 121→139, 5800→6000: 251→364). A=0,8, period 1000: 1 → 1755; the same pattern with bigger swings (4400→4600→4800: 241→421→448 while the sun falls 1,47→0,53→0,24).
- Bench (dump, 2000 gens, best of 5; the machine was loaded by other sessions, so the spread is ±20% as noted in the Bench javadoc): HEAD medians 455,6 / 385,9 / 390,1 gen/s, best 544,8 / 405,6 / 420,6; with this change medians 431,9 / 433,4 / 342,2, best 455,2 / 467,3 / 384,3. No difference that is larger than the noise.
- `Zones` and the zone texts in the legend still describe the sun **without** seasons (the mean picture; ZonesTest is unchanged). Backlog item below.

## T6 notes

- New package `ru.cyberbiology.test.tools`. Wiring in `MainWindow` is one call, `ToolPalette.install(...)` in the constructor, plus `tools.paintOverlay(g)` in `paintPanel.paint` and `tools.onFrame(world)` in `paint()`. The old tooltip (`CustomListener`, `describeBot`, `showBotTooltip`) is gone from `MainWindow` (`PlayerWindow` still has its own).
- **UI:** a second toolbar row under the speed bar (the NORTH slot is now a 2-row panel; `install` wraps whatever was there): tools «Осмотр / Ластик / Органика / Бот / Копировать геном», brush size 1/3/5/9 + shape (Квадрат/Круг; circle 3 = a cross), genome preset list, the buffer label and a hint label. The right side is now a `JTabbedPane` `MainWindow.sideTabs` with the tabs «Легенда» (T4 `LegendPanel`) and «Осмотр» (`InspectPanel`); the «Легенда» toolbar toggle hides/shows the whole tabbed panel (so the map width is unchanged).
- **Threading:** `Tool.apply` runs on the EDT and only calls `world.enqueue(w -> WorldEdits.xxx(w, cells))` (modifications) or `world.enqueueRead(...)` (reads). `WorldEdits` (erase / placeOrganic / placeBot(s) / readGenome) is plain static code on a `World`, to be called on the world thread (or directly in tests while the worker is not started). A drag sends one edit per mouse event, covering the Bresenham segment between the two cells (`Brush.stroke`), so fast moves leave no holes. Mouse → cell is `Math.floorDiv(x, BOTW)`; cells outside the world are dropped.
- **Inspector:** `InspectPanel.select` stores the **bot object**, not the cell: it follows the bot while it moves (organic keeps sinking as the same object). `InspectPanel.onFrame(world)` runs on the world thread from `MainWindow.paint()` (every frame, and after every repaint while paused), builds an immutable `BotInfo` (fields, decoded genome rows) and posts it with `invokeLater`. If the object disappears (eaten, erased, world replaced by T5) the panel says so. The genome list highlights the row of the current `adr` with «►» and scrolls to it only when `adr` changes; the full text of a row is in its tooltip. Decoding is `BotInfo.describeCell` (`getDescription` text; a value with no controller is shown as «переход +N»); `Bot.getGeneController(int)` is the new public accessor. `AbstractView.botColor(r,g,b,health,mineral)` became `public` (colour swatch).
- **Tools semantics:** «Ластик» uses `Bot.deleteBot` (multicell links cleaned). «Органика» and «Бот» place only on **empty** cells (erase first to replace). Organic is placed as `LV_ORGANIC_SINK`, health 0. A placed bot has `WorldEdits.PLACED_BOT_HEALTH` = 500 energy, grey 170/170/170 like Adam, random direction from the world RNG, `adr` 0; its genome bytes are clamped to 0..63 (an unknown command would crash the world). «Копировать геном» copies only living bots and then selects the preset «Из буфера».
- **Presets (`GenomePresets`):** «Адам» (all 25), «Хищник» (28 eat forward → organic/bot: eat again, empty: step forward; wall: turn by 1; the jump tables only use values that are never executed as commands, and it uses neither 31 nor 49, which T7 registers), «Случайный» (64 random commands 0..63, a different one per placed cell), «Из буфера».
- **Extension points for T12 (genome editor):** `ToolPalette.getBuffer()` → `GenomeBuffer` (`get()` copy / `set(byte[], source)` / listeners; the array inside is immutable, safe to read from any thread); `ToolPalette.addPreset(GenomePreset)` adds a named factory `SplittableRandom -> byte[]` (null = skip the cell) to the list; `ToolPalette.getInspector()`; `BotInfo.describeCell/decodeGenome` for the grid texts; `WorldEdits.placeBot(world, x, y, genome)`. To edit a living bot's genome the editor should do `world.enqueue(w -> bot.mind[i] = ...)` on the bot looked up by cell (the inspector's `markedCell()` is the shown cell) and call `InspectPanel.select` again to refresh. A new tool is one `Tool` implementation added to `Tools.all()`.
- **For T8 (organic `HOLD`):** when a cell is emptied, the organic above it has to be woken up. `WorldEdits.erase` empties cells directly through `Bot.deleteBot`, so whatever hook T8 adds for «cell emptied» must be called from there too (and placed organic should start in the state T8 expects).
- Tests: `ToolsTest` (brush shapes/clipping/stroke, erase incl. multicell links, place organic/bot/genome clamping, presets run, predator eats/walks, buffer/copy, inspector decoding, edits through `enqueue` while paused and while running at unlimited speed). Checked by hand in the real window (a throwaway Swing driver with synthetic mouse events, not committed): all tools on a running world at «Макс» and on a paused one, no exceptions.

## T8 notes

- **Three `WorldParams` entries** (so they have persistence in `properties.xml` and a row in «Параметры мира» for free; on/off switches are 0/1 spinners like `seasons`): `organicHold` (default 1), `organicLifetime` (generations, default 0 = off), `scanAlternate` (default 0).
- **HOLD.** `Bot.step()` for an organic cell: if `botMove(down)` did not move it (floor, organic, bot below) and it was `LV_ORGANIC_SINK` and `organicHold` is on, it becomes `LV_ORGANIC_HOLD`; `World.doGeneration` skips HOLD cells with one field read (and still passes them to the recorder, as before). `World.cellEmptied(x, y)` wakes the HOLD organic directly above (HOLD -> SINK); it is called from the only two places that write `matrix[..] = null`: `Bot.moveBot` (old cell of a moving bot or sinking organic) and `Bot.deleteBot` (death-free removals: eaten, `WorldEdits.erase`, decay). **A new code path that empties a cell must call `world.cellEmptied(x, y)`.** Invariant: a HOLD organic always has something (or the floor) directly below it. Code that puts HOLD organic into a matrix by hand (old tests, snapshots, dumps) breaks it: `World.wakeAllOrganic()` fixes that (called by `applySnapshot` and `Bench.load`); switching `organicHold` off wakes everything once (`holdUsed` flag).
- **Why the result is unchanged:** organic has no RNG calls and no effect except moving down when the cell below is null; a blocked organic therefore does nothing, and skipping it until something below is emptied gives exactly the same moves in the same order (the wake-up marks it SINK, so it is tried at its normal scan position). The state `alive` differs (1 instead of 2), so `WorldHash` (test code) hashes HOLD as SINK; the determinism hash `0x14a3375a2525de11` and the bench end hashes are **unchanged**, and `OrganicTest.holdDoesNotChangeTheWorld` compares a hold-on and a hold-off run. Inspector/stats/views already treated 1 and 2 alike («органика (лежит)»).
- **Decay (`organicLifetime` > 0).** An organic cell disappears (the cell becomes empty, the organic above it wakes) when `generation - organicSince >= organicLifetime`, checked at the start of the generation. `Bot.organicSince` is set in `bot2Organic` and `WorldEdits.placeOrganic` via `World.organicBorn`. Cost: a FIFO queue (`decayQueue`, ordered by birth) instead of scanning HOLD cells, only maintained while decay is on. Switching decay on later: existing organic counts its lifetime from that generation (queue rebuilt by one scan of the matrix); off: queue dropped. Eaten/erased organic leaves a stale queue entry that is ignored. **Minerals: the organic's minerals just vanish with it** (nothing is given to a bot below or to the soil; there is no soil layer). Idea for later in the Backlog.
- **Scan order (`scanAlternate`).** On odd generations the row is scanned right-to-left (`x = width-1 .. 0`); rows are always top to bottom (reversing y would let a whole column of organic fall in one generation). Works with `lastStepGeneration`, which is order independent.
- **Recording fix on the way (no rule change):** `doGeneration` wrote a stepped bot to the frame at its OLD cell, so a bot that stepped down/right (skipped later by the scan) was missing from the frame; now it is written where it stands (`OrganicTest.everyOccupiedCellIsWrittenToTheFrame`).
- **Bench** (`Bench`, test code): `run` got a 6th argument `params` (e.g. `organicHold=0`, `organicLifetime=500,scanAlternate=1`), and a new `compare [file] [gens] [warmup] [repeats] [paramsA] [paramsB]` alternates A and B in ONE JVM on the same dump (default A `organicHold=1` vs B `organicHold=0`) — much steadier than separate runs on a noisy machine. `gradlew.bat bench --args="compare build/bench/world.dump 2000 1000 9"`.
- **Numbers** (2000 gens, warm-up 1000, 9 alternating repeats, best / median, gen/s). Dump 1: `dump 1 14000` (47,9k alive, 38k organic): HOLD 209,5 / 194,3 vs no HOLD 185,0 / 171,9 = **+13%**. Dump 2: `dump 1 10500` (23k alive, 58k organic): HOLD 337,1 / 328,0 vs 264,5 / 260,4 = **+26-27%**. Master before T8 (separate runs, best of 7): dump 1 197,4, dump 2 285,7. Rendering is ~0.5-0.6 ms of the ~5 ms/generation in dump 1. The end-of-run hashes are identical in all variants (`0xe44b936682cda56b`, `0x29c680ac339fdd26`).
- Tests: `OrganicTest` (HOLD/wake-up on erase, move, eat, decay; column collapse same as without HOLD; flag off; decay on/off/late; scan order; params file round trip; recorder). `ToolsTest.organicSinksAndStopsAtBottom` now expects HOLD at the bottom.

## T12 notes

- Классы в `tools`: `GenomeText` (формат файла и подписи ячеек, без Swing), `GenomeEditor` (диалог), `WorldEdits.setGenome(world, bot, genome)` (правка живого бота). Подключение: в `InspectPanel` внизу кнопка «Редактировать геном» (включена, пока показан живой бот; обработчик ставит `ToolPalette` через `setEditHandler`), в панели инструментов кнопка «Править буфер». `MainWindow` не менялся.
- **Диалог:** сетка 8x8; в ячейке номер `#i`, число и подпись (`getDescription`, либо «переход +N», если у числа нет команды; подписи берутся без бота - они от бота не зависят). Правка: щелчок по ячейке, затем число 0-63 в поле (после щелчка фокус и выделение уже в поле: набрал число, Enter) или список из 64 значений («28 - съесть в относительном напралении»); поле и список связаны. Изменённые ячейки подсвечены жёлтым (относительно последнего применения). Кнопки: «Применить к боту» / «Применить в буфер», «В буфер» (только при правке бота), «Сбросить», шаблон Адам/Хищник/Случайный + «Подставить», «Загрузить…», «Сохранить…», «Закрыть» (спрашивает, если есть неприменённые правки). Окно не модальное: мир идёт дальше.
- **Правка бота:** `ToolPalette.editSelectedBot()` читает бота и копию его генома в потоке мира (`enqueueRead`), открывает окно в EDT; «Применить» делает `world.enqueue(w -> WorldEdits.setGenome(w, bot, g))` (на паузе правка применяется сразу). Меняется только `mind`: `adr`, энергия, направление остаются. Если бота за это время съели/стерли/он умер, геном не применяется, и окно пишет об этом. Значения приводятся к 0..63 (`GenomeText.normalized`).
- **Буфер:** «Править буфер» открывает геном буфера (пустой - начинает с «Адама»); «Применить в буфер» кладёт его в `GenomeBuffer` (источник «редактор») и выбирает набор «Из буфера», после чего инструмент «Бот» ставит ботов с ним.
- **Формат файла** (UTF-8, документирован в javadoc `GenomeText`): `#` - комментарий до конца строки; первая значимая строка - заголовок `CyberBiology genome v1` (регистр и пробелы не важны); дальше ровно 64 целых 0..63 через пробел, табуляцию, запятую или `;` в любом числе строк (запись: 8 в строке с комментарием «ячейки a..b»). Разбор строгий; ошибки (нет заголовка, не число, вне 0..63, лишние/недостающие числа, не UTF-8, нет файла) приходят как `GenomeFormatException` с номером строки и показываются в окне диалогом и в строке состояния; геном в редакторе при этом не меняется. Расширение по умолчанию при сохранении - `.genome.txt` (загружать можно любой `.txt`).
- Тесты: `GenomeEditorTest` (круговой прогон формата, комментарии/BOM/CRLF, 12 видов неверного ввода, ошибки чтения файла, подписи ячеек, `setGenome` на живом/мёртвом/стёртом боте, применение через очередь правок на паузе и на ходу, «Бот» из буфера). Окно проверено руками одноразовым драйвером (настоящий `MainWindow`, не в репозитории): выбор бота → «Редактировать геном» → ячейка 5 := 28 → «Применить к боту» (геном бота в мире изменился) → «В буфер» (буфер и подпись обновились), файл записан и прочитан обратно. **Не проверено в живом окне:** диалоги выбора файла и окна ошибок (они модальные; логика формата покрыта тестами), мышью поставить бота из буфера (проверено вызовом `placeBots` с набором из буфера).

## T13 notes

- **Диспетчеризация:** `Bot.step()` вызывает `Bot.runCommand(command, fixed)` - один `switch` с прямыми вызовами `botEat`, `botMove` и т.д. вместо `genes[command].onGene(this)`. Флаг `World.fixedRules` по-прежнему читается один раз за ход; команды 31 и 49 при `fixed = false` уходят в `default` (безусловный переход), как раньше. Классы `gene/*` и таблицы `Bot.geneController` / `geneControllerOld` оставлены: подписи команд (инспектор, редактор, подсказки) и эталон для теста. **Новая команда = новый `case` в `runCommand` + класс в `gene/*` с `getDescription` и `onGene` (эталон), иначе `BotDispatchTest` упадет.**
- **Органика:** вместо `botMove(this, 5, 1)` - `Bot.sink()` (строго вниз, без расчета направления и без сравнения геномов с живым ботом снизу, результат которого органике не нужен).
- **Проверка:** `BotDispatchTest` - каждая команда 0..63 × оба набора правил × 400 случайных окрестностей 7×9 (органика HOLD/SINK, цепочки многоклеточных, родня, боты у стен): `onGene` против `switch`, сравниваются результат, каждая клетка (с координатами связей) и следующее число генератора мира; плюс `sink()` против `botMove(…, 5, 1)`. Тест сразу поймал ошибку переноса (у команды 48 сначала потерялась вторая мутация). Хеши детерминизма не изменились (`0x14a3375a2525de11`, старые правила `0x9213a57715eeab3b`), хеш конца бенча тоже (`0xe44b936682cda56b`).
- **Профиль JFR** (дамп 1, 47,9 тыс. живых / 38 тыс. органики, `jfr print --events jdk.ExecutionSample`): ~35% выборок - цикл обхода в `World.doGeneration` (чтение `bot.alive`/`lastStepGeneration` у разбросанных по памяти объектов), ~24% - тонущая органика (чтение клетки снизу и над ней), ~18% - `mind[adr]` и вызов команды в `step()`, ~10% - отрисовка (`AbstractView.fillRect`, раз в 10 поколений), ~4% - `botEatSun`. То есть мир упирается в промахи кэша, а не в вызов через интерфейс: JIT и раньше справлялся с ним хорошо.
- **Замер:** машина была сильно загружена (одна и та же база давала 155-277 пок/с в разных запусках), поэтому раздельные запуски `bench run` бесполезны. Сравнение в одной JVM (старые и новые классы в двух загрузчиках, 12 раундов по 1000 поколений по очереди A/B, без отрисовки): база лучший 211,0 / медиана 165,7 пок/с, T13 213,8 / 164,7; отношение T13/база по раундам - медиана **0,995** (0,845…1,136). **Ускорения в пределах шума нет**, критерий «быстрее» не выполнен; задача закрыта, потому что дальнейший выигрыш лежит в раскладке памяти (T14), а не в диспетчеризации. Скрипт сравнения (не в репозитории): `URLClassLoader` на `build/classes/java/{main,test}` двух версий, `Bench.load` + `World.runHeadless` через reflection.
- **Попутные исправления** (при параметрах по умолчанию мир не меняется, хеши те же):
  - `botGive` ограничивал минералы получателя зашитым 999 вместо `WorldParams.mineralCap` (T9 пропустил это место).
  - Команда 45 «минералы прибавляются?» проверяла `y > height/2` вместо 1-й зоны минералов `height / mineralBand1Den * mineralBand1Num` - при измененных зонах ответ расходился с настоящим накоплением минералов. `GeneIsMineralGrow` исправлен так же.
  - `SnapshotReader.checkBot` теперь отклоняет снимок/запись с командой генома вне 0..63, `adr` вне 0..63, направлением вне 0..7 или `alive` вне 0..3: раньше такой файл загружался, а первый же ход бота падал (`ArrayIndexOutOfBounds`), мир вставал на паузу. Тест `SnapshotTest.invalidBotValuesAreRejected`.
  - `PlayerWindow` брал `Bot.geneController[command]` напрямую (падение подсказки на поврежденной записи) - теперь `Bot.getGeneController`.

## T14 notes

- **Раскладка:** см. «T14 design note» в разделе T14. Мир - `World.cells` (`Cells`): массивы по клеткам `y * width + x`, `alive == 0` - пусто. Правила (бывший `Bot.step` и все команды) - методы `Cells`, работают с номером клетки и «текущим ботом» `cur/curX/curY`. Перемещение копирует данные клетки (поля + 64 байта генома).
- **Новое поле бота** = массив в `Cells` + копирование в `moveBot` и `giveBirth` + умолчание в `spawn` (и конструкторе) + при необходимости `BotData`/`World.setBots`/`RecordManager.Item`/`WorldHash`. Иначе бот потеряет поле при шаге или рождении.
- **Фасад `Bot`:** `world.getBot(x, y)` каждый раз создает новую ссылку, сравнивать через `equals` (по `serial`), не `==`. Ссылка находит сместившегося бота сама; у исчезнувшего `exists() == false`, а геттеры бросают `IllegalStateException`. Для тестов: `world.newBot(x, y)` (умолчания прежнего `new Bot(world)`), `world.bots()`, сеттеры, `linkNext`. В горячем пути фасад не используется.
- **Эквивалентность:** `GoldenHashTest` (7 хешей, снятых на прежней реализации до переделки: умолчания, прежние правила, правки инструментами посреди прогона, исчезновение органики + чередование обхода, без HOLD, сезоны и другие параметры, 300 поколений полного мира из дампа) - все совпали без правок. Хеши `DeterminismTest` не изменились (`0x14a3375a2525de11`, старые правила `0x9213a57715eeab3b`), хеш конца `bench run` тоже (`0xe44b936682cda56b`).
- **Замер** (дамп 1, машина загружена, разброс большой):
  - в одной JVM (старые и новые классы в двух загрузчиках, 8 раундов по 1000 поколений по очереди, без отрисовки): старая лучший 304 / медиана 194 пок/с, новая 481 / 414; отношение новая/старая по раундам - медиана **1,78** (1,58…2,28);
  - `bench run` (2000 поколений, отрисовка каждые 10, 5 повторов, запуски подряд): старая медиана 190 / лучший 226 пок/с, новая 286 / 291; отрисовка кадра 0,58-0,81 -> 0,34 мс на поколение.
  - Ожидавшиеся 3-5× не получились. Профиль JFR после переделки: тонущая органика (`sink` + копирование клетки) ~28%, чтение генома и команды ~25%, `botEatSun` (первое чтение массивов бота) ~19%, обход ~15%. Время по-прежнему уходит на промахи кэша, но уже на ~15 параллельных потоков массивов, а не на разбросанные объекты.
  - **Проверено и отвергнуто:** упаковать горячие int-поля бота рядом (`int[size * 8]`: здоровье, минералы, цвет, связи, lastStep) - **0,92×** от отдельных массивов (прототип, в репозиторий не вошел).
- **Поведение изменилось только для испорченных файлов** (снимок/запись/дамп): бот с `alive = 0` (`LV_FREE`) теперь означает пустую клетку (раньше в матрице оставался «бот», который тонул как органика); связь многоклеточного восстанавливается, только если оба звена живые и ссылаются друг на друга (раньше невзаимная ссылка вела на объект, который мог уже исчезнуть). Файлы, записанные программой, всегда взаимные.
- **Изменения API:** `IWorld.setBot/restoreLinks/getWorldArray` -> `setBots(Collection<BotData>)`, `getCells()`; `IRecordManager.writeBot(Cells, int)`, `IFrame.addBot(Cells, int)`; `SnapshotReader.readFrame/readSnapshot` без мира-владельца, возвращают `BotData`; `AbstractView.aliveColor(Cells, int)`; `BotInfo.capture(Cells, int)`, `BotInfo.describeCell(byte[], int)`; `GenomeHash.of(byte[], offset, length)`; `World.organicBorn(int cell)`.
- **Не проверено вручную в окне** (Swing UI не запускался в этой сессии): отрисовка, инспектор, редактор генома, запись и проигрыватель проверены тестами и бенчмарком, но не глазами.
- `bench run` печатает «статистика: 2,0 -> 2,5 мс на снятие точки» - в пределах шума этой машины (снимается не чаще 5 раз/с), отдельно не разбиралось.

## Backlog

Add issues found during tasks here, with a short description and the file/line.

- **Recorder back-pressure blocks the world worker.** `AbstractRecordManager.stopFrame()` sleeps in a loop while the frame buffer is full, on the world thread and inside a `synchronized` method, so pause/edits wait for the disk. Better: drop/skip frames or raise `frameSkipSize` automatically (the TODO in that class).
- **Double buffer can tear.** `AbstractView` alternates two buffers, but the worker can render twice before the EDT shows the first one and overwrite the image being drawn. Only visible as a rare glitch; T3's time-based frame pacing (~30 ms) makes it rarer (not fixed: rapid Step clicks or edits can still render twice in a row). A proper fix is a hand-off (render only after the EDT has taken the previous frame).
- **`PlayerWindow` tooltip reads the matrix on the EDT** while the playback thread replaces it every frame (`PlayerWindow.CustomListener`). Harmless for display, but racy.
  - (T14) Смягчено: подсказка берет ссылку на `world.cells` один раз и сразу копирует клетку в `BotData`, поэтому смена мира посреди подсказки больше не может дать смесь двух кадров по разным полям. Чтение массивов из EDT без синхронизации осталось (значения одного кадра могут быть недописаны).
- **Rule oddities for T7 to review** (not changed, they affect the simulation): `isHealthGrow` uses `10 − 15·y/h` while `botEatSun` uses `11 − 15·y/h`; in `botEat` the victim may end up with negative minerals; `botEat` also subtracts 4 energy before the move, so a bot can reach `health ≤ 0` and still eat in the same step.
  - T7 (done): `isHealthGrow` 10 vs `botEatSun` 11 is deliberately **not** changed (T10 owns the sun formulas). The health clamp in `botEat` is done; the eat at `health ≤ 0` is not.
- **Benchmark has its own dump format** (`Bench.write/load`, gzip). It could use `RecordManager.writeSnapshot` + `SnapshotReader` now (T5 made them work without a window), but that would change the file format and the Bench numbers' baseline, so it was left alone.
- **Snapshot does not store the RNG state or the generation counter.** Loading a snapshot starts at generation 0 with a fresh seed (shown in the status bar), so "snapshot -> continue" is reproducible from the file plus that seed, but not identical to the run that produced the snapshot. A v1 format with seed/generation/RNG state would fix it.
- **Playback errors are only printed to stderr** (`PlaybackManager`, `PlayerWindow` has no error UI); a corrupt recording just stops.
- **Loading a snapshot bigger than the window** keeps the full world size, but the map panel only shows the part that fits (no scroll/zoom; T15 or a later task).
- **Bench/test commands (T2):** `gradlew test`; `gradlew bench --args="dump"` then `gradlew bench --args="run"` (details in the javadoc of `Bench`). Timing noise on a loaded machine is up to +-20%, compare the best of N runs.
- **Legend vs. world size (T4):** the world is created to fit the paint panel at the first run/step. If the user hides the legend, starts the world and shows the legend again, the right strip of the world is hidden under the legend (not resized). Fixed for good by T5 (new world sized to the panel). The zones overlay does not draw the extra +4 per multicell link of `botEatSun`, and the legend/overlay are not in `PlayerWindow`.
- **`[`/`]` bound to `VK_OPEN/CLOSE_BRACKET`**: on layouts where the bracket needs AltGr/Shift (e.g. German) the hotkeys may not fire; the toolbar buttons still work.
- **Zones overlay and legend ignore seasons (T10).** `view/Zones` and `LegendPanel.zoneRows()` show the sun without `WorldParams.seasons`; while seasons are on the drawn zone borders are only the average. Fix: pass the current `sunScale` to `Zones` (a per-generation value) or draw the range of zones. `view/Zones.java`, `view/LegendPanel.java`.
  - (T13) ~~`Zones` вообще не читает `WorldParams`~~ **Исправлено:** методы `Zones` принимают `WorldParams` (`sunEnergy`, `sunZeroRow`, `mineralLevel`, `mineralGain`, `mineralRow`; границы ищутся проходом по строкам, поэтому верны при любых значениях, в т.ч. когда 2-я зона выше 1-й или `sunSlope = 0`). `MainWindow.paint()` снимает `world.getParams()` в кадре и в EDT отдает их `MapOverlay.setParams` и `LegendPanel.setParams` (легенда перестраивается только при других значениях; тексты зон пишут числа из параметров и предупреждают, что при сезонах линии - средний уровень). `ZonesTest` сверяет с настоящим ботом при умолчаниях и трех измененных наборах. Сезоны по-прежнему не учитываются (остаток этого пункта).
- **Seasons on/off is a 0/1 spinner in «Параметры мира» (T10).** The dialog builds every row from `WorldParams.SPECS`, so a boolean is an integer spinner; a checkbox would need a `boolean` kind in `Spec`. `WorldParamsDialog.java`.
- **Organic decay returns nothing (T8).** When `organicLifetime` removes an organic cell its minerals/energy are simply gone. A softer rule would give the minerals to a living bot below (capped at `mineralCap`) or to a per-cell soil value that photosynthesis/minerals could use; that changes the economy, so it needs its own decision. `World.syncOrganic`.
- **Scan order only alternates in x (T8).** y is always top to bottom, so the top rows still act first every generation. A full fix (random or alternating rows) changes how organic falls (a column would drop in one generation when scanned bottom-up), so it was not done.
- **Tools (T6):** the right panel (legend/inspector) hidden before the world is created still leaves the world as wide as the full panel (same issue as the T4 legend note). No right-click / modifier shortcuts yet (e.g. right button = erase), and the placed-bot energy is the constant `WorldEdits.PLACED_BOT_HEALTH` (a spinner could expose it). Placing/erasing writes the matrix directly, so a running recording sees the change as a jump between frames.
- **Редактор генома (T12):** нет подсветки текущей команды (`adr`) бота в окне редактора и нет автообновления, если геном бота поменяла мутация, пока окно открыто (окно показывает копию на момент открытия, «Применить» перезапишет геном целиком). Нет копирования/вставки ячеек и отмены по шагам; «Сбросить» возвращает последнее применённое. `GenomeEditor.java`.
