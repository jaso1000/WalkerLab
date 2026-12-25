package com.jaso1000.walkerlab

import com.jaso1000.walkerlab.data.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Every spin stops on the title that was picked, inside the strip, in the same time, whatever near miss it does. */
class WheelsTest {
    @Test fun spins() {
        val kinds = HashMap<Int, Int>()
        for (n in listOf(1, 2, 3, 7, 30, 95, 400)) for (seed in 0 until 400) {
            val r = Random(seed * 31 + n)
            val target = r.nextInt(n)
            val plan = planSpin(n, target, r)
            assertEquals(target, plan.last().to % n)
            assertTrue(plan.all { it.to in 0 until lapsFor(n) * n })
            assertTrue(plan.sumOf { it.ms } in SPIN_MS - 3..SPIN_MS)
            if (n >= 3) kinds.merge(plan.size, 1, Int::plus) else assertEquals(1, plan.size)
        }
        val teased = 1 - kinds.getValue(1).toDouble() / kinds.values.sum()
        assertTrue("near misses: $teased", teased in 0.40..0.50)
    }
}
