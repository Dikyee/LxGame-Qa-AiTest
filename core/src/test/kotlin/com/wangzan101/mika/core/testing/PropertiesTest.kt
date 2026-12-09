package com.wangzan101.mika.core.testing

import org.junit.Assert.*
import org.junit.Test

class PropertiesTest {
    @Test fun aCounterexampleReportsItsSeedAndShrinksToTheFailureBoundary() {
        val result = runCatching { Properties.check("synthetic-boundary", cases = 1, seed = 123, generate = { 100 },
            shrink = { sequenceOf(it / 2, it - 1).filter { n -> n >= 0 && n < it } }) { check(it < 7) } }
        val failure = result.exceptionOrNull() as AssertionError
        assertTrue(failure.message!!.contains("Property=synthetic-boundary"))
        assertTrue(failure.message!!.contains("case=0")); assertTrue(failure.message!!.contains("counterexample=7"))
    }
}
