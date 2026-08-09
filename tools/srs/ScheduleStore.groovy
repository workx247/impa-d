import groovy.json.JsonOutput
import groovy.json.JsonSlurper

import java.nio.file.Files
import java.nio.file.StandardCopyOption

/*
 * ScheduleStore — loads and saves the learning progress (.srs/schedule.json).
 *
 * Why JSON rather than SQLite?
 *  1. groovy.json is part of the standard library -> zero dependencies, no
 *     download, the tool runs immediately on any machine that has Groovy.
 *  2. The file is readable in a Git diff. You can see what changed.
 *  3. At a few thousand cards the file size is irrelevant.
 * At ~100,000 cards SQLite would be the right call — this will never get there.
 */
class ScheduleStore {

    static final int FORMAT_VERSION = 1

    private final File file

    ScheduleStore(File file) {
        this.file = file
    }

    /*
     * Loads the states. A missing file yields an empty map, so the very first
     * run is not a special case.
     */
    Map<String, CardState> load() {
        if (!file.exists()) {
            return [:]
        }

        def root
        try {
            root = new JsonSlurper().parse(file, 'UTF-8')
        } catch (Exception e) {
            // Do NOT silently replace a corrupt file with an empty one — that
            // would destroy the entire learning history. Better to stop and let
            // the user decide. (Message is German: it reaches the terminal.)
            throw new IllegalStateException(
                    "Fortschrittsdatei ${file} ist kein gültiges JSON: ${e.message}\n" +
                    "Nichts wurde verändert. Repariere die Datei oder benenne sie um.", e)
        }

        Map<String, CardState> result = [:]
        (root.cards ?: [:]).each { String id, def v ->
            result[id] = new CardState(
                    id,
                    v.due as String,
                    (v.intervalDays ?: 0) as int,
                    (v.repetitions ?: 0) as int,
                    (v.easeFactor ?: Sm2Scheduler.EASE_START) as double,
                    (v.lapses ?: 0) as int,
                    v.lastReviewed as String,
                    (v.question ?: '') as String
            )
        }
        return result
    }

    /*
     * Saves ATOMICALLY: write to a .tmp file first, then rename.
     *
     * Why the detour? If you interrupt the program mid-write (Ctrl-C, flat
     * battery), a directly written file would contain half a JSON document —
     * and your entire learning progress would be gone. The rename is atomic on
     * POSIX file systems: there is only ever "old file" or "new file", never
     * anything in between.
     *
     * Docs: https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/nio/file/StandardCopyOption.html
     */
    void save(Map<String, CardState> states) {
        file.parentFile?.mkdirs()

        Map<String, Object> cards = [:]
        // Write sorted: otherwise the key order shuffles randomly and every Git
        // diff looks enormous even when almost nothing changed.
        states.keySet().sort().each { String id ->
            CardState s = states[id]
            cards[id] = [
                    due         : s.due(),
                    intervalDays: s.intervalDays(),
                    repetitions : s.repetitions(),
                    easeFactor  : (s.easeFactor() as double).round(4),
                    lapses      : s.lapses(),
                    lastReviewed: s.lastReviewed(),
                    question    : s.question(),
            ]
        }

        String json = JsonOutput.prettyPrint(JsonOutput.toJson([
                version: FORMAT_VERSION,
                cards  : cards,
        ]))

        File tmp = new File(file.parentFile, file.name + '.tmp')
        tmp.setText(json + '\n', 'UTF-8')
        Files.move(tmp.toPath(), file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE)
    }
}
