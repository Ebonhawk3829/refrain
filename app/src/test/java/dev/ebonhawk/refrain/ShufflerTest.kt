package dev.ebonhawk.refrain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow
import kotlin.random.Random

class ShufflerTest {
    private fun albums(vararg sizes: Int): List<List<String>> =
        sizes.mapIndexed { a, n -> (0 until n).map { "a$a/t$it" } }

    /** Mirrors Cadence: picks count as played, like a queue built in one call. */
    private fun run(s: Shuffler<String>, n: Int, rng: Random, plays: MutableMap<String, Int> = HashMap()): List<String> =
        (0 until n).map {
            val t = s.pick({ plays[it] ?: 0 }, rng)!!
            plays.merge(t, 1, Int::plus)
            t
        }

    @Test
    fun albumSharesFollowWeighting() {
        val sizes = intArrayOf(5, 12, 154)
        val alpha = Shuffler.DEFAULT_ALPHA
        val n = 60000
        val got = run(Shuffler(albums(*sizes), alpha), n, Random(1))
        val total = sizes.sumOf { it.toDouble().pow(1 - alpha) }
        sizes.forEachIndexed { a, size ->
            val want = size.toDouble().pow(1 - alpha) / total
            val share = got.count { it.startsWith("a$a/") }.toDouble() / n
            assertTrue("album of $size: share $share, want $want", abs(share - want) <= 0.01)
        }
    }

    @Test
    fun alphaOneMakesAlbumsEqual() {
        val got = run(Shuffler(albums(1, 50), alpha = 1.0), 20000, Random(2))
        val share = got.count { it.startsWith("a0/") }.toDouble() / got.size
        assertEquals(0.5, share, 0.02)
    }

    @Test
    fun albumIsWorkedThroughBeforeRepeats() {
        val got = run(Shuffler(albums(4)), 8, Random(3))
        assertEquals(4, got.take(4).toSet().size)
        assertEquals(4, got.drop(4).toSet().size)
    }

    @Test
    fun prefersLeastPlayed() {
        val plays = mutableMapOf("a0/t0" to 3, "a0/t1" to 1, "a0/t2" to 2)
        val t = Shuffler(albums(3)).pick({ plays[it] ?: 0 }, Random(4))
        assertEquals("a0/t1", t)
    }

    @Test
    fun emptyLibraryPicksNothing() {
        assertNull(Shuffler<String>(emptyList()).pick({ 0 }, Random(5)))
    }
}
