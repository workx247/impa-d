#!/usr/bin/env groovy
/*
 * scaffold.groovy — generates the note skeleton for the IPMA Level D preparation.
 *
 * Reads tools/srs/icb4-elements.tsv and creates one Markdown file per ICB4
 * competence element under notizen/.
 *
 * Comments and identifiers are English; the generated note template and the
 * console output are German, because both are part of the German study material.
 *
 * IMPORTANT PROPERTY: existing files are NEVER overwritten.
 * You can rerun this at any time after correcting or extending the TSV — notes
 * you have already written stay untouched. (That is why `if (note.exists())` is
 * checked explicitly below instead of just assigning `note.text = ...`.)
 *
 * Usage:
 *     groovy tools/srs/scaffold.groovy
 *
 * Requires Groovy 5, no external libraries.
 */

import groovy.transform.CompileStatic

// ---------------------------------------------------------------------------
// 1. Data model
// ---------------------------------------------------------------------------

/*
 * A `record` (Java 16+ / Groovy 4+, well integrated in Groovy 5) is an
 * immutable data class. Groovy generates the constructor, accessors
 * (element.number()), equals(), hashCode() and toString() automatically.
 *
 * Why a record rather than a normal class with fields? Because this object is
 * pure data that never changes after being read. Immutable objects cannot be
 * mutated accidentally somewhere far away — one of the cheapest ways to
 * eliminate a whole class of bugs.
 *
 * Docs: https://groovy-lang.org/releasenotes/groovy-4.0.html#_records
 */
record Element(String area, String number, String nameDe, String nameEn) {}

// ---------------------------------------------------------------------------
// 2. Helpers
// ---------------------------------------------------------------------------

/*
 * Turns "Kosten und Finanzierung" into "kosten-und-finanzierung".
 *
 * Umlauts are transliterated (ä -> ae) rather than simply dropped: file names
 * with umlauts do work on Linux, but they regularly cause trouble with Git
 * across operating systems (macOS normalises Unicode differently). An ASCII
 * file name is simply more robust here.
 *
 * @CompileStatic enables static type checking for this method: Groovy then
 * checks types at compile time like Java instead of at runtime. That is faster
 * and catches typos earlier — worthwhile wherever Groovy's dynamic features
 * are not actually needed.
 */
@CompileStatic
static String slug(String text) {
    return text.toLowerCase()
            .replace('ä', 'ae').replace('ö', 'oe').replace('ü', 'ue')
            .replace('ß', 'ss')
            .replaceAll(/[^a-z0-9]+/, '-')   // anything non-alphanumeric -> hyphen
            .replaceAll(/^-+|-+$/, '')       // strip leading/trailing hyphens
}

/*
 * Finds the repo root by walking up from the current directory until
 * tools/srs/icb4-elements.tsv is found.
 *
 * Why bother instead of using plain relative paths? So the script works whether
 * you call it from the repo root or from notizen/4.5-practice/. A script that
 * only works from exactly one directory is a permanent trip hazard.
 */
static File findRepoRoot() {
    File dir = new File(System.getProperty('user.dir')).absoluteFile
    while (dir != null) {
        if (new File(dir, 'tools/srs/icb4-elements.tsv').isFile()) {
            return dir
        }
        dir = dir.parentFile
    }
    return null
}

// ---------------------------------------------------------------------------
// 3. Note template  (German — this text becomes part of your study notes)
// ---------------------------------------------------------------------------

/*
 * The structure is deliberately identical everywhere, which helps twice:
 *  - you always know where a piece of information belongs;
 *  - the card parser only has to understand the "## Karten" section.
 *
 * "## Karten" holds the Q:/A: blocks that srs.groovy later reads. Everything
 * else is prose and is ignored.
 */
@CompileStatic
static String noteTemplate(Element el, String areaLabel) {
    return """\
# ${el.number()} ${el.nameDe()}

> ICB4-Kompetenzelement ${el.number()} · Bereich: ${areaLabel} · *${el.nameEn()}*

## Zweck

<!-- Worum geht es hier? 2-3 Sätze in EIGENEN Worten.
     Eigene Worte sind wichtig: was du nur abschreibst, kannst du in der
     Prüfung nicht anwenden. -->

## Schlüsselbegriffe

<!-- Begriff — kurze Definition
     Beispiel:
     Kritischer Pfad — längste Kette abhängiger Vorgänge; bestimmt die
     minimale Projektdauer. -->

## KCI (Key Competence Indicators)

<!-- Die KCI aus deiner ICB4-Ausgabe zu diesem Element übernehmen.
     Sie sind praktisch die Gliederung dessen, was geprüft wird. -->

## Notizen

<!-- Freier Fließtext, Skizzen, Beispiele aus deiner Praxis. -->

## Karten

<!-- Lernkarten im Format:

Q: Frage in einer oder mehreren Zeilen
A: Antwort in einer oder mehreren Zeilen

Zwischen zwei Karten steht eine Leerzeile.
Diese Karten entstehen aus den Notizen oben — bitte nicht hier "erfinden",
sondern aus dem verdichten, was du oben verstanden hast. -->
"""
}

// ---------------------------------------------------------------------------
// 4. Main
// ---------------------------------------------------------------------------

File repoRoot = findRepoRoot()
if (repoRoot == null) {
    System.err.println 'FEHLER: tools/srs/icb4-elements.tsv nicht gefunden.'
    System.err.println 'Bitte aus dem Repo-Verzeichnis (oder einem Unterverzeichnis) aufrufen.'
    System.exit(1)
}

File tsv = new File(repoRoot, 'tools/srs/icb4-elements.tsv')

// Readable names for the three ICB4 competence areas (folders + note header).
Map<String, String> areaLabels = [
        perspective: 'Perspective',
        people     : 'People',
        practice   : 'Practice',
]

/*
 * Read the TSV.
 *
 * Deliberately NOT a CSV parser: the file is strictly tab separated and
 * contains no quoting or embedded tabs. split('\t') is entirely sufficient and
 * saves a dependency. The moment fields could contain quotes, this would be the
 * wrong decision and a real parser would be needed.
 */
List<Element> elements = []
int lineNo = 0
tsv.eachLine('UTF-8') { String line ->
    lineNo++
    String trimmed = line.trim()
    if (trimmed.isEmpty() || trimmed.startsWith('#')) {
        return   // skip comments and blank lines
    }
    String[] parts = line.split('\t')
    if (parts.length != 4) {
        // Failing loudly and early is right here: a silently ignored line would
        // mean a missing competence element, and you would only notice that
        // while revising for the exam.
        System.err.println "FEHLER in Zeile ${lineNo}: erwartet 4 Tab-getrennte Felder, gefunden ${parts.length}"
        System.err.println "  -> ${line}"
        System.exit(1)
    }
    elements << new Element(parts[0].trim(), parts[1].trim(), parts[2].trim(), parts[3].trim())
}

// Create the files
int created = 0
int skipped = 0

elements.each { Element el ->
    String label = areaLabels[el.area()]
    if (label == null) {
        System.err.println "FEHLER: unbekannter Bereich '${el.area()}' bei ${el.number()}"
        System.exit(1)
    }

    // Folder name e.g. "4.5-practice" — the leading number keeps `ls` and the
    // file tree in the right order.
    String areaPrefix = el.number().split(/\./)[0..1].join('.')   // "4.5.4" -> "4.5"
    File dir = new File(repoRoot, "notizen/${areaPrefix}-${el.area()}")
    dir.mkdirs()

    File note = new File(dir, "${el.number()}-${slug(el.nameDe())}.md")

    if (note.exists()) {
        skipped++
        return   // NEVER overwrite — your notes are worth more than the template
    }

    note.setText(noteTemplate(el, label), 'UTF-8')
    created++
}

println "Gerüst erzeugt in ${repoRoot}/notizen/"
println "  neu angelegt : ${created}"
println "  übersprungen : ${skipped} (existierten bereits)"
println "  gesamt       : ${elements.size()} Kompetenzelemente"
