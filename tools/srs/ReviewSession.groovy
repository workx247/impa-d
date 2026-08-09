import java.time.LocalDate

/*
 * ReviewSession — the interactive drill loop.
 *
 * All user-visible strings here are German on purpose: this is the surface you
 * study German IPMA material through. Comments and identifiers are English.
 *
 * KEY DECISION: input is read from System.in, NOT from System.console().
 *
 * Reason: System.console() returns `null` as soon as stdin is not a real
 * terminal — which is the case for every `printf ... | groovy srs.groovy
 * review`. With System.console().readLine() the program would die there with a
 * NullPointerException. System.in works for both a real terminal AND a pipe.
 * That is the only reason the review loop can be tested automatically at all.
 *
 * (Verified on this machine: `groovy -e 'println System.console()'` prints
 * `null` when piped.)
 */
class ReviewSession {

    // ANSI colour codes. Disabled when the output is not a terminal, otherwise
    // control characters end up in log files and test output.
    private final boolean colour = (System.console() != null)

    private String c(String code, String text) {
        return colour ? "[${code}m${text}[0m" : text
    }

    private final BufferedReader input =
            new BufferedReader(new InputStreamReader(System.in, 'UTF-8'))

    /*
     * Runs the drill and returns the updated states. Saving deliberately does
     * NOT happen here but in the caller — this class should do one job only.
     *
     * @return map of changed states (only the cards actually graded)
     */
    Map<String, CardState> run(List<Card> due, Map<String, CardState> states, LocalDate today) {
        Map<String, CardState> changed = [:]
        int n = 0

        println ''
        println c('1;36', "Lernsession — ${due.size()} fällige Karte(n)")
        println c('2', "Enter = Antwort zeigen · 1-4 = bewerten · q = beenden und speichern")
        println ''

        for (Card card : due) {
            n++
            println c('2', '─' * 60)
            println c('1;33', "[${card.tag()}]") + c('2', "  ${n}/${due.size()}")
            println ''
            println c('1', card.question())
            print c('2', '   … Enter für die Antwort ')

            String line = input.readLine()
            if (line == null || line.trim().toLowerCase() == 'q') {
                println '\n' + c('2', 'Abgebrochen — bisheriger Fortschritt wird gespeichert.')
                break
            }

            println ''
            println c('0;32', card.answer())
            println ''

            Integer grade = readGrade()
            if (grade == null) {
                println c('2', 'Abgebrochen — bisheriger Fortschritt wird gespeichert.')
                break
            }

            CardState previous = states[card.id()] ?: CardState.fresh(card.id(), card.question(), today)
            CardState updated = Sm2Scheduler.review(previous, grade, today)
            changed[card.id()] = updated

            println c('2', "   -> nächste Wiederholung ${Sm2Scheduler.describeInterval(updated.intervalDays())} (${updated.due()})")
            println ''
        }

        return changed
    }

    /*
     * Reads a grade of 1..4. Invalid input is asked again rather than skipping
     * the card — otherwise a typo would silently lose a grading.
     *
     * @return 1..4, or null if the user quit (q or end of input)
     */
    private Integer readGrade() {
        while (true) {
            print c('1;35', '   1') + ' nochmal   ' +
                  c('1;35', '2') + ' schwer   ' +
                  c('1;35', '3') + ' gut   ' +
                  c('1;35', '4') + ' leicht   > '

            String line = input.readLine()
            if (line == null) {
                println ''
                return null       // end of input (pipe exhausted)
            }

            String s = line.trim().toLowerCase()
            if (s == 'q') {
                return null
            }
            if (s in ['1', '2', '3', '4']) {
                return s as Integer
            }

            println c('0;31', "   '${line}' ist keine gültige Note. Bitte 1, 2, 3, 4 oder q.")
        }
    }
}
