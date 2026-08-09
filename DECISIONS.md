# Design decisions

Why this project is built the way it is. Each entry states the decision, the
reasoning, and — importantly — what it costs. A decision with no stated cost is
usually a decision that wasn't really examined.

Written 2026-08-09, when the environment was first set up.

---

## 1. Build a flashcard tool instead of using an existing one

**Decision.** Write a small spaced-repetition CLI in Groovy rather than adopt an
existing application.

**Rationale.** The terminal flashcard category is genuinely niche — there is no
"boring, everyone-uses-it" option comparable to `git` or `vim`. The realistic
candidates were surveyed before deciding:

| Tool | Storage | Scheduler | State |
|---|---|---|---|
| [repeater](https://github.com/shaankhosla/repeater) | cards inside `.md` notes | FSRS | actively maintained, ~424 stars |
| [Anki](https://apps.ankiweb.net/) (`extra/anki` in Manjaro) | own SQLite DB | FSRS | the mainstream option; GUI, syncs to phone |
| [flashdown](https://github.com/SteveRidout/flashdown) | `.fd` plain text | SM-2-like | author states it is not actively developed |
| [GoCard](https://github.com/DavidMiserak/GoCard), [Hashcards](https://borretti.me/article/hashcards-plain-text-spaced-repetition), [mdfc](https://github.com/bttger/markdown-flashcards) | markdown | varies | small hobby projects |

`repeater` was the strongest off-the-shelf fit and Anki the safest long-term bet.
Building instead was chosen deliberately: the certification is a months-long
effort running alongside learning to code, and a tool with a real user and real
requirements teaches more than a tutorial. The scope is small enough to finish
(~600 lines) and the algorithm is old enough to be well documented.

**Cost.** No mobile review, no ecosystem, no shared decks, and every bug is now
ours. If studying stalls because the tool is broken, that is a self-inflicted
wound — Anki would never have had that failure mode. Mitigation: the card format
is plain text, so migrating to Anki later is an export script, not a rewrite.

---

## 2. Cards live inside the notes, not in a separate deck

**Decision.** Flashcards are `Q:`/`A:` blocks embedded in the same Markdown file
as the prose they were distilled from. There is no deck file.

**Rationale.** The intended workflow is: write notes over time, then repeatedly
distill their essentials into cards. If cards lived in a separate file, every
edit to a note would raise the question of whether the deck still matches — and
that synchronisation burden is exactly the kind of friction that kills a study
habit. Keeping them together also means a card's full context is a few lines
away when it turns out to be badly worded.

**Cost.** The parser has to be tolerant of arbitrary prose surrounding the
cards, and a card cannot easily be shared between two topics.

---

## 3. SM-2 as the scheduling algorithm, not FSRS

**Decision.** Implement [SM-2](https://super-memory.com/english/ol/sm2.htm)
(SuperMemo 2, 1987), the algorithm Anki used for years.

**Rationale.** SM-2 fits in about 40 lines that can be read and understood in
one sitting: an ease factor per card, intervals of 1 day, then 6 days, then
multiplied by the ease. Since one purpose of this project is learning, an
algorithm you can reason about beats one that merely performs better. FSRS is a
17-parameter model fitted to review logs — excellent at prediction, opaque as a
teaching object, and pointless without a review history to train on.

**Cost.** SM-2 schedules measurably worse than FSRS, especially for cards you
repeatedly fail. Expect somewhat more reviews than strictly necessary.

---

## 4. Card identity is a hash of the question text

**Decision.** A card's ID is the SHA-256 of its normalised question (lowercased,
whitespace collapsed), truncated to 12 hex characters. Progress is keyed by that
ID in `.srs/schedule.json`.

**Rationale.** Progress must survive normal editing of notes, and the question is
the most stable part of a card — reformatting, fixing the answer, or moving the
card to another file all leave it untouched. The alternative was for the tool to
write `<!-- id: ... -->` markers back into the notes. That is more robust, but it
means the program mutates your source files, and readable notes were judged more
valuable than perfect progress retention.

**Cost.** Rewording a **question** creates a new card and orphans the old
progress. Rewording an **answer** is free. `./srs doctor` reports orphans so the
damage is visible rather than silent. Truncating to 48 bits also makes collisions
theoretically possible; at the scale of a few thousand cards this is negligible,
and `doctor` reports duplicate IDs.

---

## 5. Progress is JSON, and it is committed to Git

**Decision.** State lives in `.srs/schedule.json`, written atomically, and is
explicitly *not* in `.gitignore`.

**Rationale.** Three reasons for JSON over SQLite: `groovy.json` is part of the
standard library, so the tool has zero dependencies and never downloads anything;
the file is readable in a Git diff; and at a few thousand cards, size is
irrelevant. Committing it means the learning history survives a machine change
and can be inspected over time — it is arguably the most valuable file here,
since the notes can be rewritten but the review history cannot be reconstructed.

Writing is atomic — a temp file plus `ATOMIC_MOVE` — because a direct write
interrupted by Ctrl-C or a dead battery would leave half-written JSON and destroy
the entire history. Related: `ScheduleStore.load()` throws on malformed JSON
instead of falling back to an empty map. A silent fallback would quietly erase
everything on a parse error.

**Cost.** Every study session produces a Git diff in that file. Keys are written
sorted so the diffs stay minimal, but they are still noise.

---

## 6. Separate class files plus a `./srs` wrapper, not one script

**Decision.** The code is split into `Card`, `CardState`, `MarkdownCardParser`,
`Sm2Scheduler`, `ScheduleStore`, `ReviewSession` and an `srs.groovy` entry point,
launched through a `./srs` shell wrapper.

**Rationale.** The original plan was a single well-commented file, which would
have run with a bare `groovy tools/srs/srs.groovy`. Testing that assumption
showed Groovy does **not** put the running script's own directory on the
classpath — a sibling class fails with `No such property` unless `-cp` is passed
explicitly. Since a single file also cannot be imported by a test script, the
split was the better answer, and the wrapper hides the `-cp` flag. `./srs review`
is nicer to type anyway.

**Cost.** One more moving part, and running the tool without the wrapper requires
remembering `-cp tools/srs`.

---

## 7. No external dependencies, and therefore no Spock or JUnit

**Decision.** Tests are plain Groovy scripts using `assert`. Nothing is fetched
with `@Grab`.

**Rationale.** A dependency-free tool runs on any machine with Groovy installed,
offline, with no build step and no version conflicts. Adding Spock would mean a
network download on every fresh checkout — a poor trade for a personal study
tool. Groovy's built-in "power assertions" already print every sub-expression
with its value on failure, which covers most of what a test framework provides
at this scale.

**Cost.** No fixtures, no parameterised tests, no test runner or reporting. Each
test file counts its own passes and prints a total. This stops scaling somewhere
around a few hundred tests; there are currently 23.

---

## 8. Logic is separated from I/O so it can be tested

**Decision.** `Sm2Scheduler.review()` is a pure function that takes the current
date as a parameter instead of calling `LocalDate.now()`. `CardState` and `Card`
are immutable records. `MarkdownCardParser.parseText()` works on a string, with
file walking layered on top.

**Rationale.** This is the single design choice that makes the test suite
possible. Because the scheduler never touches the clock or the disk,
`test-sm2.groovy` simulates a full year of reviews in milliseconds with no setup
and no cleanup. Because the parser works on strings, its tests need no fixture
files. The interactive review loop is the only genuinely hard-to-test part, and
it was kept as thin as possible for that reason.

Relatedly, `ReviewSession` reads `System.in` rather than `System.console()`.
`System.console()` returns `null` whenever stdin is not a terminal, so the
obvious-looking `System.console().readLine()` would crash under a pipe — and
would have made the review loop untestable. Reading `System.in` works in both a
real terminal and a pipe, which is what allows the end-to-end check:

```bash
printf '\n3\n\n3\nq\n' | ./srs review
```

**Cost.** Slightly more plumbing: the date has to be threaded through call sites
that would otherwise just ask the clock.

---

## Open items

- The German competence-element names in `tools/srs/icb4-elements.tsv` are a
  translation, not a quotation. The pma (Austria) and GPM (Germany) editions word
  them differently — they need checking against the edition actually being used.
- The project domain uses **13** Practice elements here. The generic ICB4 lists
  14; "Select and balance" applies only to programme and portfolio management.
- `doctor`'s duplicate-question detection is implemented but only lightly
  exercised. Orphan detection has been verified.
- If phone review is ever wanted, the clean addition is an `export` command
  emitting CSV for Anki import — additive, no redesign needed.
