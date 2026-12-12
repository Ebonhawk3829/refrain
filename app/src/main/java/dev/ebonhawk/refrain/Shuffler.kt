package dev.ebonhawk.refrain

import kotlin.math.pow
import kotlin.random.Random

/**
 * Cadence's shuffle (projects/cadence/internal/store/shuffle.go), ported.
 *
 * Each pick first chooses an album, weighted by size^(1-alpha), then takes
 * that album's least-played track, breaking ties at random. alpha = 0 makes
 * every track equally likely; alpha = 1 makes every album equally likely.
 */
class Shuffler<T>(private val albums: List<List<T>>, alpha: Double = DEFAULT_ALPHA) {
    private val cum = DoubleArray(albums.size)
    private val total: Double

    init {
        var t = 0.0
        albums.forEachIndexed { i, a ->
            t += a.size.toDouble().pow(1 - alpha)
            cum[i] = t
        }
        total = t
    }

    val isEmpty: Boolean get() = albums.isEmpty()

    /** Picks one track. [plays] gives a track's play count. */
    fun pick(plays: (T) -> Int, rng: Random): T? {
        if (albums.isEmpty()) return null
        val r = rng.nextDouble() * total
        var k = 0
        while (k < cum.size - 1 && cum[k] <= r) k++
        return leastPlayed(albums[k], plays, rng)
    }

    companion object {
        const val DEFAULT_ALPHA = 0.775

        /** Picks uniformly among the tracks with the fewest plays. */
        fun <T> leastPlayed(tracks: List<T>, plays: (T) -> Int, rng: Random): T {
            var best = tracks.first()
            var bestN = plays(best)
            var ties = 1
            for (i in 1 until tracks.size) {
                val t = tracks[i]
                val n = plays(t)
                if (n < bestN) {
                    best = t; bestN = n; ties = 1
                } else if (n == bestN) {
                    ties++
                    if (rng.nextInt(ties) == 0) best = t
                }
            }
            return best
        }
    }
}
