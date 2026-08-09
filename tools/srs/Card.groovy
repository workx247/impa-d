/*
 * Card — a single flashcard as read from a Markdown note.
 *
 * This is pure data with no behaviour: parsed, passed around, displayed.
 * Hence `record` (immutable; Groovy generates the constructor, accessors,
 * equals(), hashCode() and toString() for you).
 *
 * IMPORTANT — how Card relates to CardState:
 *   Card      = the content (question/answer), lives in your .md file.
 *   CardState = the learning progress (when it is due again), lives in
 *               .srs/schedule.json.
 * The two are linked by `id`. The split is deliberate: you can rewrite your
 * notes freely without the progress file being touched.
 */
record Card(
        String id,          // stable key: SHA-256 of the normalised question (12 hex chars)
        String question,    // question text, possibly multi-line (joined with spaces)
        String answer,      // answer text, possibly multi-line
        String tag,         // e.g. "4.5.4" — derived from the file name
        String sourceFile,  // path relative to the repo root, for error messages
        int lineNumber      // line the "Q:" sits on — makes problems findable
) {}
