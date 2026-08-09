/*
 * Tests for Sm2Scheduler.
 *
 * Usage (from the repo root):
 *     groovy -cp tools/srs tools/srs/test/test-sm2.groovy
 *
 * Note how simple these tests are: no file system, no clock, no cleanup
 * afterwards. That is the payoff for Sm2Scheduler being a pure function that
 * receives the date as a parameter instead of calling LocalDate.now().
 */

import java.time.LocalDate

int passed = 0
LocalDate today = LocalDate.of(2026, 8, 9)

void check(String name, Closure test) {
    test()
    println "  ok   ${name}"
}

CardState fresh(String question = 'Testfrage') {
    return CardState.fresh('abc123', question, LocalDate.of(2026, 8, 9))
}

// ---------------------------------------------------------------------------

check('a new card is due immediately and counts as new') {
    def s = fresh()
    assert s.isDue(today)
    assert s.isNew()
    assert s.easeFactor() == 2.5d
    assert s.repetitions() == 0
}
passed++

check('first correct answer -> interval of 1 day') {
    def s = Sm2Scheduler.review(fresh(), 3, today)
    assert s.repetitions() == 1
    assert s.intervalDays() == 1
    assert s.due() == '2026-08-10'
    assert s.lastReviewed() == '2026-08-09'
    assert !s.isNew()
}
passed++

check('second correct answer -> interval of 6 days') {
    def s = Sm2Scheduler.review(fresh(), 3, today)
    s = Sm2Scheduler.review(s, 3, LocalDate.parse(s.due()))
    assert s.repetitions() == 2
    assert s.intervalDays() == 6
    assert s.due() == '2026-08-16'
}
passed++

check('from the third repetition the interval grows with the ease') {
    def s = fresh()
    def day = today
    3.times {
        s = Sm2Scheduler.review(s, 3, day)
        day = LocalDate.parse(s.due())
    }
    // 3rd repetition: 6 days * ease (2.5 is unchanged for grade 3 / quality 4) = 15
    assert s.repetitions() == 3
    assert s.intervalDays() == 15
}
passed++

check('grade 3 (good) leaves the ease unchanged') {
    def s = Sm2Scheduler.review(fresh(), 3, today)
    assert s.easeFactor() == 2.5d
}
passed++

check('grade 4 (easy) raises the ease, grade 2 (hard) lowers it') {
    assert Sm2Scheduler.review(fresh(), 4, today).easeFactor() > 2.5d
    assert Sm2Scheduler.review(fresh(), 2, today).easeFactor() < 2.5d
}
passed++

check('grade 1 (again) resets progress and counts a lapse') {
    def s = fresh()
    def day = today
    3.times {
        s = Sm2Scheduler.review(s, 3, day)
        day = LocalDate.parse(s.due())
    }
    assert s.intervalDays() == 15

    def afterForgetting = Sm2Scheduler.review(s, 1, day)
    assert afterForgetting.repetitions() == 0
    assert afterForgetting.intervalDays() == 1
    assert afterForgetting.lapses() == 1
    assert afterForgetting.easeFactor() < s.easeFactor()   // the ease stays penalised
}
passed++

check('the ease never drops below the minimum of 1.3') {
    def s = fresh()
    20.times { s = Sm2Scheduler.review(s, 1, today) }
    assert s.easeFactor() >= Sm2Scheduler.EASE_MINIMUM
    assert s.easeFactor() == Sm2Scheduler.EASE_MINIMUM
}
passed++

check('invalid grades are rejected') {
    boolean thrown = false
    try {
        Sm2Scheduler.review(fresh(), 5, today)
    } catch (IllegalArgumentException e) {
        thrown = true
    }
    assert thrown, 'grade 5 should have raised an IllegalArgumentException'
}
passed++

check('due dates: a card due tomorrow is not due today') {
    def s = Sm2Scheduler.review(fresh(), 3, today)
    assert !s.isDue(today)
    assert s.isDue(today.plusDays(1))
    assert s.isDue(today.plusDays(5))   // overdue counts as due too
}
passed++

check('a well-learned card reaches a long interval within a year') {
    // Reality check: always "good" -> the card should disappear from daily life.
    def s = fresh()
    def day = today
    8.times {
        s = Sm2Scheduler.review(s, 3, day)
        day = LocalDate.parse(s.due())
    }
    assert s.intervalDays() > 365, "expected > 365 days, was ${s.intervalDays()}"
}
passed++

check('the interval description is readable (German: it is CLI output)') {
    assert Sm2Scheduler.describeInterval(1) == 'morgen'
    assert Sm2Scheduler.describeInterval(6) == 'in 6 Tagen'
    assert Sm2Scheduler.describeInterval(60).contains('Monaten')
    assert Sm2Scheduler.describeInterval(400).contains('Jahren')
}
passed++

println "\n${passed} tests passed."
