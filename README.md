# IPMA Level D — study environment

Markdown notes covering every ICB4 competence element, plus a small
self-written spaced-repetition flashcard tool for the terminal.

**Language convention:** study material is German (the notes in `notizen/`, the
note templates, and the CLI's own output, since that is the surface you study
through). Everything functional — code, comments, identifiers, documentation —
is English.

## The workflow

1. **Write notes** in `notizen/`, one file per ICB4 competence element.
2. **Distill cards** — condense the essentials into `Q:`/`A:` blocks in the
   `## Karten` section of that same file.
3. **Drill** — `./srs review`.

Cards live **inside** the note they came from. There is no second deck to keep
in sync, and a card's context is never more than a few lines away.

## Usage

```bash
./srs review                      # drill the cards due today
./srs review notizen/4.5-practice # one competence area only
./srs review --limit 20           # cap the session length
./srs list                        # every card the parser sees (debugging)
./srs stats                       # learning state
./srs doctor                      # find problems
```

During a review: **Enter** reveals the answer, then **1** nochmal · **2** schwer ·
**3** gut · **4** leicht. **q** quits and saves.

## Card format

```markdown
## Karten

Q: Was bestimmt der kritische Pfad?
A: Die minimal mögliche Projektdauer.

Q: Was ist der Unterschied zwischen Aufwand und Dauer?
A: Aufwand ist die Arbeitsmenge (Personentage), Dauer die verstrichene
Kalenderzeit.
```

Questions and answers may span several lines; a blank line ends the card. Text
outside such blocks is ignored, so write notes normally. HTML comments
(`<!-- ... -->`) are skipped, so the examples in the generated templates do not
accidentally become cards.

## Worth knowing: card identity

A card's ID is the SHA-256 hash of its **question**.

- You can rewrite the **answer** freely — progress is kept.
- Changing the **question**'s wording creates a new card and orphans the old
  progress. `./srs doctor` lists such cases.

This is a deliberate trade-off; the reasoning is in
[DECISIONS.md](DECISIONS.md).

## Layout

```
notizen/            28 ICB4 competence elements (Perspective 5, People 10, Practice 13)
tools/srs/          the flashcard tool
  icb4-elements.tsv data source for the note skeleton
  scaffold.groovy   generates notizen/ from the TSV (never overwrites)
  srs.groovy        command line entry point
  MarkdownCardParser.groovy · Sm2Scheduler.groovy · ScheduleStore.groovy · ReviewSession.groovy
  test/             tests, no external dependencies
.srs/schedule.json  your learning progress (belongs in the Git repo)
lernprotokoll.md    exam date, sessions, self-assessment
srs                 wrapper script (sets the classpath)
DECISIONS.md        why the project is built this way
```

## Tests

```bash
groovy -cp tools/srs tools/srs/test/test-parser.groovy
groovy -cp tools/srs tools/srs/test/test-sm2.groovy
```

No external dependencies — deliberately no Spock or JUnit, since both would
require an `@Grab` download. Groovy's built-in power assertions already print
every sub-expression with its value on failure.

## Why `./srs` and not `groovy tools/srs/srs.groovy`?

Groovy does **not** put the running script's directory on the classpath.
Without `-cp tools/srs`, `srs.groovy` cannot find its sibling classes and fails
with `No such property: Card`. The wrapper handles that.

## Technical notes

- **Groovy 5.0.8**, JDK 21. No external libraries — `groovy.json` is part of the
  standard library, so nothing is ever downloaded at runtime.
- **SM-2** as the scheduling algorithm
  ([original description](https://super-memory.com/english/ol/sm2.htm)).
  Deliberately not FSRS: SM-2 fits in 40 comprehensible lines.
- Progress is saved **atomically** (temp file + rename), so an interruption
  mid-write cannot corrupt the file.

See [DECISIONS.md](DECISIONS.md) for the full reasoning behind these choices,
including what each one costs.

## Still to verify

The German competence-element names in `tools/srs/icb4-elements.tsv` are a
**translation, not a quotation**. pma (Austria) and GPM (Germany) word some of
them differently — check them against the edition you actually use. After a
correction, rerun `groovy tools/srs/scaffold.groovy`; existing notes are not
overwritten.

Also to verify: the project domain uses **13** Practice elements here. The
generic ICB4 standard lists 14; "Select and balance" applies only to programme
and portfolio management.
