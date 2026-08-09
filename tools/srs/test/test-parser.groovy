/*
 * Tests for MarkdownCardParser.
 *
 * Deliberately WITHOUT Spock or JUnit: both would need @Grab and therefore a
 * network download on every run on a fresh machine. Groovy's plain `assert` is
 * entirely sufficient here — and Groovy has excellent assert output ("power
 * assertions") that shows every sub-expression with its value on failure.
 *
 * Usage (from the repo root):
 *     groovy -cp tools/srs tools/srs/test/test-parser.groovy
 */

int passed = 0

void check(String name, Closure test) {
    test()
    println "  ok   ${name}"
}

// ---------------------------------------------------------------------------

def p = { -> new MarkdownCardParser() }

check('reads a simple card') {
    def cards = p().parseText('Q: Was ist X?\nA: Ein Y.', '4.5.4', 'test.md')
    assert cards.size() == 1
    assert cards[0].question() == 'Was ist X?'
    assert cards[0].answer() == 'Ein Y.'
    assert cards[0].tag() == '4.5.4'
    assert cards[0].lineNumber() == 1
}
passed++

check('joins multi-line questions and answers') {
    def text = '''Q: Erste Zeile
zweite Zeile
A: Antwort Teil eins
Antwort Teil zwei
'''
    def cards = p().parseText(text, 't', 'test.md')
    assert cards.size() == 1
    assert cards[0].question() == 'Erste Zeile zweite Zeile'
    assert cards[0].answer() == 'Antwort Teil eins Antwort Teil zwei'
}
passed++

check('a blank line ends the card') {
    def text = '''Q: Frage eins
A: Antwort eins

Das hier ist Fließtext und gehört nicht mehr zur Antwort.

Q: Frage zwei
A: Antwort zwei
'''
    def cards = p().parseText(text, 't', 'test.md')
    assert cards.size() == 2
    assert cards[0].answer() == 'Antwort eins'
    assert cards[1].question() == 'Frage zwei'
}
passed++

check('prose containing a colon produces no card') {
    def text = '''Der kritische Pfad: die längste Kette abhängiger Vorgänge.
Beachte: das ist keine Lernkarte.
'''
    def cards = p().parseText(text, 't', 'test.md')
    assert cards.isEmpty()
}
passed++

check("a 'Q:' without an 'A:' is reported, not silently swallowed") {
    def parser = p()
    def cards = parser.parseText('Q: Frage ohne Antwort\n\nQ: Gute Frage\nA: Gute Antwort', 't', 'test.md')
    assert cards.size() == 1
    assert cards[0].question() == 'Gute Frage'
    assert parser.problems.size() == 1
    assert parser.problems[0].contains('ohne zugehöriges')
}
passed++

check('empty text yields no cards and no problems') {
    def parser = p()
    assert parser.parseText('', 't', 'test.md').isEmpty()
    assert parser.problems.isEmpty()
}
passed++

check('HTML comments are ignored (the template pitfall)') {
    def text = '''## Karten

<!-- Beispielformat:

Q: Beispielfrage die NICHT gelernt werden soll
A: Beispielantwort

-->

Q: Echte Frage
A: Echte Antwort
'''
    def cards = p().parseText(text, 't', 'test.md')
    assert cards.size() == 1
    assert cards[0].question() == 'Echte Frage'
}
passed++

check('line numbers stay correct despite stripped comments') {
    def text = '''Zeile 1
<!-- Kommentar Zeile 2
Kommentar Zeile 3 -->
Q: Frage in Zeile 4
A: Antwort
'''
    def cards = p().parseText(text, 't', 'test.md')
    assert cards.size() == 1
    assert cards[0].lineNumber() == 4
}
passed++

check('the same question yields the same id, regardless of spacing and case') {
    assert MarkdownCardParser.idFor('Was ist X?') == MarkdownCardParser.idFor('  was   IST   x?  ')
    assert MarkdownCardParser.idFor('Was ist X?') != MarkdownCardParser.idFor('Was ist Y?')
    assert MarkdownCardParser.idFor('Was ist X?').length() == 12
}
passed++

check('the topic is derived from the file name') {
    assert MarkdownCardParser.tagFor(new File('4.5.4-ablauf-und-termine.md')) == '4.5.4'
    assert MarkdownCardParser.tagFor(new File('4.4.10-ergebnisorientierung.md')) == '4.4.10'
    assert MarkdownCardParser.tagFor(new File('lernprotokoll.md')) == 'lernprotokoll'
}
passed++

// ---------------------------------------------------------------------------
// Integration test against the REAL templates: a freshly generated, not yet
// filled note must yield no cards at all. This is where the HTML comment
// pitfall would strike.
// ---------------------------------------------------------------------------

File repoRoot = new File('.').absoluteFile
while (repoRoot != null && !new File(repoRoot, 'tools/srs/icb4-elements.tsv').isFile()) {
    repoRoot = repoRoot.parentFile
}

if (repoRoot != null) {
    check('empty templates produce no ghost cards') {
        def parser = p()
        def cards = parser.parseTree(new File(repoRoot, 'notizen'), repoRoot)
        def fromTemplate = cards.findAll { it.question().contains('Frage in einer oder mehreren Zeilen') }
        assert fromTemplate.isEmpty(), "template example was read as a card: ${fromTemplate}"
    }
    passed++
} else {
    println '  --   integration test skipped (repo root not found)'
}

println "\n${passed} tests passed."
