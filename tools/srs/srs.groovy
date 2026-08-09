#!/usr/bin/env groovy
/*
 * srs.groovy — flashcard command line for the IPMA Level D preparation.
 *
 * User-visible output is German (it is the study interface); comments and
 * identifiers are English.
 *
 * Easiest to call through the wrapper script in the repo root:
 *
 *     ./srs review              # drill due cards
 *     ./srs review notizen/4.5-practice   # one competence area only
 *     ./srs list                # show all detected cards (parser debugging)
 *     ./srs stats               # overview of the learning state
 *     ./srs doctor              # find problems in cards and progress file
 *
 * Direct invocation works too, but needs the classpath:
 *     groovy -cp tools/srs tools/srs/srs.groovy review
 *
 * Why -cp is required: Groovy does NOT put the running script's own directory
 * on the classpath. Without it, srs.groovy cannot find its sibling classes
 * (Card, Sm2Scheduler, ...). That is exactly what ./srs is for.
 */

import java.time.LocalDate

// ---------------------------------------------------------------------------
// Locate the repo root (same logic as scaffold.groovy)
// ---------------------------------------------------------------------------

static File findRepoRoot() {
    File dir = new File(System.getProperty('user.dir')).absoluteFile
    while (dir != null) {
        if (new File(dir, 'tools/srs/icb4-elements.tsv').isFile()) return dir
        dir = dir.parentFile
    }
    return null
}

File repoRoot = findRepoRoot()
if (repoRoot == null) {
    System.err.println 'FEHLER: Repo-Wurzel nicht gefunden (tools/srs/icb4-elements.tsv fehlt).'
    System.exit(1)
}

// ---------------------------------------------------------------------------
// Parse arguments
// ---------------------------------------------------------------------------

String command = args.length > 0 ? args[0] : 'help'

// Optional path + optional --limit N
String pathArg = null
int limit = Integer.MAX_VALUE
for (int i = 1; i < args.length; i++) {
    if (args[i] == '--limit' && i + 1 < args.length) {
        limit = args[++i] as int
    } else if (!args[i].startsWith('--')) {
        pathArg = args[i]
    }
}

File targetPath = pathArg ? new File(pathArg).absoluteFile : new File(repoRoot, 'notizen')
File stateFile = new File(repoRoot, '.srs/schedule.json')
LocalDate today = LocalDate.now()

// ---------------------------------------------------------------------------
// Shared groundwork: read the cards
// ---------------------------------------------------------------------------

def parser = new MarkdownCardParser()
List<Card> cards = parser.parseTree(targetPath, repoRoot)
def store = new ScheduleStore(stateFile)
Map<String, CardState> states = store.load()

// ---------------------------------------------------------------------------
// Commands
// ---------------------------------------------------------------------------

switch (command) {

    case 'list':
        if (cards.isEmpty()) {
            println 'Keine Karten gefunden.'
            println "Gesucht in: ${targetPath}"
            println 'Karten entstehen aus Q:/A:-Blöcken im Abschnitt "## Karten" einer Notiz.'
            break
        }
        printf('%-12s  %-8s  %-10s  %s%n', 'ID', 'THEMA', 'FÄLLIG', 'FRAGE')
        cards.each { Card card ->
            CardState s = states[card.id()]
            String due = s ? s.due() : 'neu'
            String q = card.question().length() > 60 ? card.question()[0..57] + '...' : card.question()
            printf('%-12s  %-8s  %-10s  %s%n', card.id(), card.tag(), due, q)
        }
        println ''
        println "${cards.size()} Karte(n) in ${targetPath.name}/"
        if (parser.problems) {
            println "${parser.problems.size()} Problem(e) — Details mit: ./srs doctor"
        }
        break

    case 'stats':
        if (cards.isEmpty()) {
            println 'Keine Karten gefunden. Schreibe zuerst Q:/A:-Blöcke in deine Notizen.'
            break
        }
        def dueCards = cards.findAll { Card card ->
            CardState s = states[card.id()]
            return s == null || s.isDue(today)
        }
        def newCards = cards.findAll { states[it.id()] == null }
        def matured = cards.findAll { Card card ->
            CardState s = states[card.id()]
            return s != null && s.intervalDays() >= 21
        }

        println ''
        println 'Lernstand gesamt'
        printf('  %-22s %d%n', 'Karten insgesamt', cards.size())
        printf('  %-22s %d%n', 'heute fällig', dueCards.size())
        printf('  %-22s %d%n', 'noch nie gelernt', newCards.size())
        printf('  %-22s %d  (Intervall >= 21 Tage)%n', 'gefestigt', matured.size())

        println ''
        println 'Nach Kompetenzbereich'
        // Group by the first two levels of the number: "4.5.4" -> "4.5"
        cards.groupBy { it.tag().split(/\./).take(2).join('.') }
                .sort { it.key }
                .each { String area, List<Card> group ->
                    int d = group.count { Card card ->
                        CardState s = states[card.id()]
                        return s == null || s.isDue(today)
                    }
                    printf('  %-8s %3d Karten, %3d fällig%n', area, group.size(), d)
                }
        println ''
        break

    case 'doctor':
        int found = 0
        println ''

        if (parser.problems) {
            println "Probleme beim Einlesen (${parser.problems.size()}):"
            parser.problems.each { println "  - ${it}" }
            found += parser.problems.size()
            println ''
        }

        // Duplicate questions: two cards with an identical question would share
        // one progress entry, because the key is derived from the question.
        def duplicates = cards.groupBy { it.id() }.findAll { it.value.size() > 1 }
        if (duplicates) {
            println "Doppelte Fragen (${duplicates.size()}) — sie teilen sich denselben Lernfortschritt:"
            duplicates.each { String id, List<Card> group ->
                println "  - '${group[0].question()}'"
                group.each { println "      ${it.sourceFile()}:${it.lineNumber()}" }
            }
            found += duplicates.size()
            println ''
        }

        // Orphaned states: present in schedule.json but in no note any more.
        // Most common cause: a question was reworded.
        Set<String> knownIds = cards.collect { it.id() } as Set
        def orphans = states.findAll { !knownIds.contains(it.key) }
        if (orphans) {
            println "Verwaiste Fortschritts-Einträge (${orphans.size()}):"
            println '  (Frage wurde umformuliert oder gelöscht — der Fortschritt hängt jetzt in der Luft)'
            orphans.each { String id, CardState s ->
                println "  - ${id}  '${s.question()}'"
            }
            found += orphans.size()
            println ''
        }

        if (found == 0) {
            println 'Keine Probleme gefunden.'
            println ''
        }
        break

    case 'review':
        def dueCards = cards.findAll { Card card ->
            CardState s = states[card.id()]
            return s == null || s.isDue(today)
        }

        if (dueCards.isEmpty()) {
            println ''
            println cards.isEmpty()
                    ? 'Keine Karten gefunden. Schreibe zuerst Q:/A:-Blöcke in deine Notizen.'
                    : "Nichts fällig. Alle ${cards.size()} Karten sind für heute erledigt."
            println ''
            break
        }

        // Shuffle: otherwise you memorise the order instead of the content.
        // Shuffle first, then truncate.
        Collections.shuffle(dueCards)
        if (dueCards.size() > limit) {
            dueCards = dueCards[0..<limit]
        }

        def session = new ReviewSession()
        Map<String, CardState> changed = session.run(dueCards, states, today)

        if (changed) {
            states.putAll(changed)
            store.save(states)
            println "${changed.size()} Karte(n) bewertet und gespeichert."
        } else {
            println 'Nichts bewertet — Fortschrittsdatei unverändert.'
        }
        println ''
        break

    default:
        println '''
srs — Lernkarten für die IPMA-Level-D-Vorbereitung

  ./srs review [pfad] [--limit N]   fällige Karten abfragen
  ./srs list   [pfad]               alle erkannten Karten anzeigen
  ./srs stats                       Lernstand im Überblick
  ./srs doctor                      Probleme in Karten/Fortschritt finden

Kartenformat in den Markdown-Notizen:

  Q: Was bestimmt der kritische Pfad?
  A: Die minimal mögliche Projektdauer.

Frage und Antwort dürfen mehrzeilig sein; eine Leerzeile beendet die Karte.
'''
        break
}
