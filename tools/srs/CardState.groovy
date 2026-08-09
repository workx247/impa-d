import java.time.LocalDate

/*
 * CardState — the learning progress of one card (the SM-2 state).
 *
 * Also a `record`, therefore immutable. The scheduler does not MUTATE a
 * CardState, it returns a NEW one. Why that is the better choice: a pure
 * function (same input -> same output, no side effects) can be tested with no
 * setup at all. That is exactly why Sm2Scheduler is trivial to test while the
 * interactive review loop is not.
 */
record CardState(
        String id,
        String due,           // ISO date "2026-08-12" — when is the card due again?
        int intervalDays,     // current interval in days
        int repetitions,      // consecutive successful reviews
        double easeFactor,    // how "easy" this card is; starts at 2.5, floor 1.3
        int lapses,           // how often it was forgotten completely (grade 1)
        String lastReviewed,  // ISO date, or null if never reviewed
        String question       // copy of the question text so `doctor` can name orphans
) {

    /*
     * Builds the initial state for a card that has never been studied.
     * It is due immediately (due = today), so it shows up in the next review.
     */
    static CardState fresh(String id, String question, LocalDate today) {
        return new CardState(id, today.toString(), 0, 0, 2.5d, 0, null, question)
    }

    /* Is the card due on this day? (overdue counts as due) */
    boolean isDue(LocalDate today) {
        return !LocalDate.parse(due).isAfter(today)
    }

    /* Never answered? Used by the statistics. */
    boolean isNew() {
        return repetitions == 0 && lastReviewed == null
    }
}
