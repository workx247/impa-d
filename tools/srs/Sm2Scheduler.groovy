import java.time.LocalDate

/*
 * Sm2Scheduler — the SM-2 algorithm (SuperMemo 2, Piotr Woźniak 1987).
 *
 * SM-2 is the classic spaced-repetition algorithm and was Anki's default for
 * years. It was chosen deliberately: it fits in ~40 lines and can genuinely be
 * UNDERSTOOD. More modern schedulers (FSRS) predict better but are a machine
 * learning model with 17 parameters — that would explain nothing here.
 *
 * Description of the original:
 * https://super-memory.com/english/ol/sm2.htm
 *
 * DESIGN: this class is a pure function.
 * It reads no files, writes nothing, and never asks the clock (today's date is
 * passed IN). That is precisely why test-sm2.groovy can simulate a year of
 * studying in milliseconds with no setup. If you take one thing away from this
 * project: separating logic from I/O is what makes tests trivial.
 */
class Sm2Scheduler {

    static final double EASE_MINIMUM = 1.3d   // floor, otherwise "hell cards" appear daily forever
    static final double EASE_START = 2.5d

    /*
     * Grades an answer and returns the NEW state.
     *
     * @param state  the previous state
     * @param grade  1..4  (1 = again, 2 = hard, 3 = good, 4 = easy)
     * @param today  today's date (passed in so this stays testable)
     */
    static CardState review(CardState state, int grade, LocalDate today) {
        if (grade < 1 || grade > 4) {
            throw new IllegalArgumentException("Grade must be between 1 and 4, was: ${grade}")
        }

        /*
         * Map our 4 buttons onto the original's 0..5 scale.
         * SM-2 treats anything below 3 as "not recalled". We therefore map to
         * 2..5: grade 1 -> quality 2 (failed), grades 2..4 -> 3..5.
         */
        int quality = grade + 1

        double ease = state.easeFactor()
        int repetitions = state.repetitions()
        int interval = state.intervalDays()
        int lapses = state.lapses()

        /*
         * The ease formula from the original. It makes cards you keep rating
         * "easy" grow in ever larger jumps, while difficult cards stay on a
         * tight schedule.
         *
         *   quality 5 -> +0.10   (easy)
         *   quality 4 ->  0.00   (good, unchanged)
         *   quality 3 -> -0.14   (hard)
         *   quality 2 -> -0.32   (failed)
         */
        ease = ease + (0.1d - (5 - quality) * (0.08d + (5 - quality) * 0.02d))
        if (ease < EASE_MINIMUM) {
            ease = EASE_MINIMUM
        }

        if (grade == 1) {
            // Forgotten: back to the start. The reduced ease is kept, so the
            // card stays in tighter rotation permanently.
            repetitions = 0
            interval = 1
            lapses = lapses + 1
        } else {
            repetitions = repetitions + 1
            if (repetitions == 1) {
                interval = 1          // first successful review: tomorrow
            } else if (repetitions == 2) {
                interval = 6          // second: in 6 days (value from the original)
            } else {
                // From here the interval grows exponentially with the ease.
                interval = Math.max(1, (int) Math.round(interval * ease))
            }
        }

        return new CardState(
                state.id(),
                today.plusDays(interval as long).toString(),
                interval,
                repetitions,
                ease,
                lapses,
                today.toString(),
                state.question()
        )
    }

    /*
     * Human-readable interval for display after grading.
     * The returned strings are German because they are CLI output.
     */
    static String describeInterval(int days) {
        if (days <= 1) return 'morgen'
        if (days < 30) return "in ${days} Tagen"
        if (days < 365) return "in ${(days / 30d).round(1)} Monaten"
        return "in ${(days / 365d).round(1)} Jahren"
    }
}
