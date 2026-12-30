package com.pwnall.pwnger

import kotlin.math.hypot
import kotlin.random.Random
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test

private const val HOUR = 3600

/** What the crowd is like. Lengths are in metres, times in seconds. */
private data class Crowd(
    val people: Int,
    val side: Double = 22.0,
    /** Guests in one group: it depends on the phone of the owner. */
    val seats: Int = 7,
    val walk: Double = 1.0,
    /** The share of those who switch off for good. */
    val leave: Double = 0.0,
    val late: Int = 20,
    /** Phones that hold a group and never talk: their program is stuck, or it is somebody else's. */
    val stuck: Int = 0,
    /** Phones that enter one group after another and never talk: they only take the seats. */
    val mute: Int = 0,
    /** In some groups guests hear only the owner. */
    val apart: Boolean = false,
    /** The share of phones tied to an access point: they gather groups on its channel only. */
    val tied: Double = 0.3,
    /** Two camps so far apart, where nobody moves, and that many people who walk between them. */
    val between: Double = 0.0,
    val messengers: Int = 0,
    /** The phone gives no refusal: an attempt to join nobody lasts until our own limit. */
    val dumb: Boolean = false,
    /** So many always share, and so many after them only join. */
    val share: Int = 0,
    val join: Int = 0,
)

/** An hour of a crowd by the real rules of [wander], with an imaginary clock and air. */
@OptIn(ExperimentalCoroutinesApi::class)
private class Hour(val c: Crowd, val random: Random, val test: TestScope) {
    val phones = mutableListOf<Phone>()
    val now get() = (test.currentTime / 1000).toInt()

    /** How many seconds a letter was on its way to a person, counted from when both were there. */
    val times = mutableListOf<Int>()

    inner class Phone(val number: Int) : Air {
        var x = random.nextDouble() * c.side + if (number % 2 == 1) c.between else 0.0
        var y = random.nextDouble() * c.side
        val tied = random.nextDouble() < c.tied
        val stuck = number in c.people until c.people + c.stuck
        val mute = number >= c.people + c.stuck
        val starts = random.nextInt(c.late)
        val writes = starts + random.nextInt(if (c.late > 60) 60 else HOUR / 2)
        var on = false
        var owner: Phone? = null
        var channel = 0
        var since = 0
        var busy = 0
        var count = 0uL

        /** With whom and when, and how many letters we had then. Emptied together with our name. */
        val told = mutableMapOf<Phone, Pair<Int, Int>>()
        val letters = mutableSetOf<Phone>()

        fun far(p: Phone) = hypot(x - p.x, y - p.y)
        fun hears(p: Phone) = p.on && p.owner === p && far(p) < 30

        override suspend fun join(place: Int): Boolean {
            delay((if (place == ANYWHERE) 8 else 3).seconds)
            // The one heard best, and that is not always the nearest. How many are there already is not known yet.
            val to = phones.filter { it !== this && hears(it) && place in setOf(ANYWHERE, it.channel) }.minByOrNull { far(it) * (1 + random.nextDouble()) }
            if (to == null) {
                delay((if (place == ANYWHERE) 12 else 5).seconds)
                if (c.dumb) delay((if (place == ANYWHERE) 10 else 7).seconds)
                return false
            }
            delay(4.seconds)
            // Every tenth attempt fails for no reason, as it does on real phones.
            if (!hears(to) || phones.count { it.owner === to } > c.seats || random.nextInt(10) == 0) {
                delay(8.seconds)
                return false
            }
            enter(to)
            return true
        }

        override suspend fun open(place: Int): Boolean {
            delay(3.seconds)
            if (tied && place != ANYWHERE) return false
            channel = if (place == ANYWHERE) 5180 else place
            enter(this)
            return true
        }

        private fun enter(to: Phone) {
            owner = to
            since = now
            for (p in phones) p.told -= this
            told.clear()
        }

        override suspend fun inside(): Boolean {
            owner = owner?.takeIf(::hears)
            return owner != null
        }

        override suspend fun leave() {
            owner = null
            delay(1.seconds)
        }

        override fun talks() = count

        /** Whether it is time to come to [p]: the pauses are those of the core. */
        fun due(p: Phone): Boolean {
            val (last, had) = told[p] ?: return true
            val near = phones.count { it.owner === owner } - 1
            return now - last >= if (letters.size > had) (near / 2).coerceIn(1, 8) else 8
        }

        fun take(from: Set<Phone>) {
            for (l in from) if (letters.add(l)) times += now - maxOf(l.writes, starts, l.starts)
        }
    }

    private suspend fun Phone.go(toX: Double, toY: Double) {
        val steps = (hypot(toX - x, toY - y) / c.walk).toInt() + 1
        val (dx, dy) = (toX - x) / steps to (toY - y) / steps
        repeat(steps) {
            delay(1.seconds)
            x += dx
            y += dy
        }
    }

    private suspend fun Phone.walk() {
        var side = 0
        while (true) {
            if (number < c.messengers) go(c.side / 2 + c.between * (++side % 2), c.side / 2) else go(random.nextDouble() * c.side, random.nextDouble() * c.side)
            delay(random.nextInt(60).seconds)
        }
    }

    private suspend fun talk(a: Phone, b: Phone) {
        val group = a.owner ?: return
        delay((1 + random.nextInt(4)).seconds)
        a.busy--
        b.busy--
        if (listOf(a, b).any { it.owner !== group || !it.hears(group) } || random.nextInt(10) == 0) return
        val (hers, his) = a.letters.toSet() to b.letters.toSet()
        a.take(his)
        b.take(hers)
        for ((p, q) in listOf(a to b, b to a)) {
            p.count++
            p.told[q] = now to p.letters.size
        }
    }

    /** Everybody in a group hears everybody, the owner passes it on. An address comes in a few seconds. */
    private fun CoroutineScope.meet() {
        for ((owner, group) in phones.filter { it.on }.groupBy { it.owner }) if (owner?.on == true) {
            val there = group.filter { !it.stuck && !it.mute && now - it.since >= 5 }
            for ((i, a) in there.withIndex()) for (b in there.drop(i + 1)) {
                if (c.apart && a !== owner && b !== owner) continue
                if (a.busy < 4 && b.busy < 4 && (a.due(b) || b.due(a)) && random.nextBoolean()) {
                    a.busy++
                    b.busy++
                    launch { talk(a, b) }
                }
            }
        }
    }

    /** Returns how many letters have not come to all of those who stayed, though one of them has it. */
    suspend fun run(): Int {
        repeat(c.people + c.stuck + c.mute) { phones += Phone(it) }
        for (p in phones) test.backgroundScope.launch {
            delay(p.starts.seconds)
            p.on = true
            if (p.stuck) {
                if (!p.open(PLACES.random(random))) p.open(ANYWHERE)
            } else if (p.mute) {
                while (true) {
                    if (PLACES.shuffled(random).any { p.join(it) }) while (p.inside()) delay(5.seconds)
                }
            } else {
                if (c.walk > 0 && (c.between == 0.0 || p.number < c.messengers)) launch { p.walk() }
                launch {
                    delay((p.writes - p.starts).seconds)
                    if (p.on) p.letters += p
                }
                val role = when {
                    p.number < c.share -> Role.SHARE
                    p.number < c.share + c.join -> Role.JOIN
                    else -> Role.BOTH
                }
                val wanders = launch { wander(p, role, random, test.testScheduler.timeSource) }
                if (random.nextDouble() < c.leave) {
                    delay(random.nextInt(HOUR).seconds)
                    p.on = false
                    wanders.cancel()
                }
            }
        }
        while (now < HOUR) {
            test.backgroundScope.meet()
            delay(2.seconds)
        }
        val stayed = phones.filter { it.on && !it.stuck && !it.mute }
        val all = stayed.flatMap { it.letters }.toSet()
        return stayed.sumOf { (all - it.letters).size }
    }
}

class WanderTest {
    private fun check(what: String, most: Int, runs: Int, crowd: Crowd) {
        val times = mutableListOf<Int>()
        var lost = 0
        for (seed in 1..runs) runTest {
            val hour = Hour(crowd, Random(seed), this)
            lost += hour.run()
            times += hour.times
        }
        times.sort()
        val (half, nearly, last) = listOf(.5, .9, .99).map { times[(times.size * it).toInt()] }
        println("CROWD $what: 50% in $half s, 90% in $nearly s, 99% in $last s, lost $lost of ${times.size + lost}")
        assertTrue(what, nearly < most && lost * 100 <= times.size)
    }

    @Test
    fun `letters get round the crowd`() {
        check("2 people", 240, 40, Crowd(2))
        check("2, the second comes up to ten minutes later", 400, 40, Crowd(2, late = 600))
        check("2 phones that give no refusal", 400, 40, Crowd(2, dumb = true))
        check("5", 300, 16, Crowd(5))
        check("5 and a stuck phone", 400, 16, Crowd(5, stuck = 1))
        check("2, one shares, one joins", 240, 40, Crowd(2, share = 1, join = 1))
        check("5, two share, three join", 300, 16, Crowd(5, share = 2, join = 3))
        check("15", 400, 8, Crowd(15))
        check("15, three share, six join", 400, 8, Crowd(15, share = 3, join = 6))
        check("50", 500, 3, Crowd(50))
        check("50, a third leaves", 500, 3, Crowd(50, leave = .33))
        check("50, four guests in a group", 600, 3, Crowd(50, seats = 4))
        check("50, nobody moves", 500, 3, Crowd(50, walk = 0.0))
        check("50 and five stuck phones", 600, 3, Crowd(50, stuck = 5))
        check("50 and ten who only take seats", 600, 3, Crowd(50, mute = 10))
        check("50, guests hear only the owner", 600, 3, Crowd(50, apart = true))
        check("60 on a hectare", 600, 3, Crowd(60, side = 100.0))
        check("60 on 4 hectares", 1200, 3, Crowd(60, side = 200.0))
        check("40 in two camps, 3 walk between", 1200, 3, Crowd(40, between = 150.0, messengers = 3))
    }
}
