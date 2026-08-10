import java.security.MessageDigest

/*
 * MarkdownCardParser — reads Q:/A: blocks out of Markdown notes.
 *
 * Format:
 *
 *     Q: Was bestimmt der kritische Pfad?
 *     A: Die minimal mögliche Projektdauer.
 *
 * Question and answer may span several lines. A blank line (or a new "Q:") ends
 * the card. Anything outside such a block is prose and is ignored, so you can
 * write notes completely normally.
 *
 * PITFALL this parser deliberately handles:
 * The template produced by scaffold.groovy contains an EXAMPLE with "Q:" and
 * "A:" inside an HTML comment (<!-- ... -->). Without special handling the
 * parser would manufacture a ghost card from every one of the 28 empty
 * templates. HTML comments are therefore stripped before parsing. This is
 * exactly the kind of bug you only find by testing against real data.
 */
class MarkdownCardParser { // zxcv

    /*
     * Collects problems (e.g. a "Q:" with no "A:") for the `doctor` command.
     * NOTE: these strings are user-facing — `./srs doctor` prints them verbatim
     * — so they are written in German like the rest of the CLI output.
     */
    List<String> problems = []

    // -----------------------------------------------------------------------
    // Public API
    // -----------------------------------------------------------------------

    /*
     * Walks a directory recursively for .md files and reads all cards.
     * Order is stable/alphabetical so output is reproducible.
     */
    List<Card> parseTree(File root, File repoRoot) {
        List<Card> all = []
        if (!root.exists()) {
            problems << "Pfad existiert nicht: ${root}"
            return all
        }

        List<File> files = []
        if (root.isFile()) {
            files << root
        } else {
            root.eachFileRecurse { File f ->
                if (f.isFile() && f.name.endsWith('.md')) {
                    files << f
                }
            }
        }

        files.sort { it.absolutePath }
        files.each { File f ->
            // Path relative to the repo — shorter, more readable error messages.
            String relative = repoRoot.toPath().relativize(f.toPath()).toString()
            all.addAll(parseText(f.getText('UTF-8'), tagFor(f), relative))
        }
        return all
    }

    /*
     * Parses a string. Kept separate from the file layer so tests need no file
     * system at all — which makes them fast and independent.
     */
    List<Card> parseText(String text, String tag, String sourceFile) {
        List<Card> cards = []
        List<String> lines = stripHtmlComments(text).readLines()

        int i = 0
        while (i < lines.size()) {
            String line = lines[i].trim()

            if (!line.startsWith('Q:')) {
                i++
                continue
            }

            int startLine = i + 1                            // 1-based, as shown in an editor
            List<String> question = [line.substring(2).trim()]
            i++

            // Collect continuation lines of the question until "A:", a blank
            // line, a new "Q:" or end of file.
            while (i < lines.size()) {
                String t = lines[i].trim()
                if (t.startsWith('A:') || t.isEmpty() || t.startsWith('Q:')) break
                question << t
                i++
            }

            // No "A:" found -> incomplete card. Do not skip it silently: record
            // it so `doctor` can show it.
            if (i >= lines.size() || !lines[i].trim().startsWith('A:')) {
                problems << "${sourceFile}:${startLine} — 'Q:' ohne zugehöriges 'A:'"
                continue   // i is already positioned correctly (possibly on the next "Q:")
            }

            List<String> answer = [lines[i].trim().substring(2).trim()]
            i++
            while (i < lines.size()) {
                String t = lines[i].trim()
                if (t.isEmpty() || t.startsWith('Q:')) break
                answer << t
                i++
            }

            String questionText = question.join(' ').trim()
            String answerText = answer.join(' ').trim()

            if (questionText.isEmpty() || answerText.isEmpty()) {
                problems << "${sourceFile}:${startLine} — leere Frage oder Antwort"
                continue
            }

            cards << new Card(idFor(questionText), questionText, answerText, tag, sourceFile, startLine)
        }

        return cards
    }

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    /*
     * Removes <!-- ... --> blocks but REPLACES them with the same number of
     * newlines. Why bother? So that line numbers in error messages still match
     * what you see in your editor. A parser that reports wrong line numbers is
     * worse to debug against than one that reports none at all.
     */
    static String stripHtmlComments(String text) {
        StringBuilder out = new StringBuilder()
        int i = 0
        while (i < text.length()) {
            int start = text.indexOf('<!--', i)
            if (start < 0) {
                out.append(text.substring(i))
                break
            }
            out.append(text.substring(i, start))

            int end = text.indexOf('-->', start)
            if (end < 0) {
                // Unterminated comment: drop the rest, but keep its newlines.
                out.append('\n' * text.substring(start).count('\n'))
                break
            }
            String comment = text.substring(start, end + 3)
            out.append('\n' * comment.count('\n'))
            i = end + 3
        }
        return out.toString()
    }

    /*
     * Stable card key = SHA-256 of the NORMALISED question, truncated to 12 hex
     * characters.
     *
     * Normalisation: lowercase, collapse runs of whitespace, trim. That way the
     * key does not change when you only move a line break or add a space.
     *
     * DELIBERATE LIMITATION: if you change a question's WORDING, a new key is
     * produced and that card's progress is orphaned. The answer, by contrast,
     * can be rewritten freely. `doctor` lists orphaned entries.
     */
    static String idFor(String question) {
        String normalised = question.toLowerCase().replaceAll(/\s+/, ' ').trim()
        byte[] hash = MessageDigest.getInstance('SHA-256').digest(normalised.getBytes('UTF-8'))
        return hash.encodeHex().toString().substring(0, 12)
    }

    /*
     * Derives the topic from the file name: "4.5.4-ablauf-und-termine.md" -> "4.5.4".
     * Falls back to the file name without extension if the pattern does not match.
     */
    static String tagFor(File f) {
        def m = (f.name =~ /^(\d+(?:\.\d+)+)/)
        return m ? m[0][1] : f.name.replaceAll(/\.md$/, '')
    }
}
