package com.pwnall.pwnger

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.pwnall.pwnger.ui.crosses
import com.pwnall.pwnger.ui.follows
import com.pwnall.pwnger.ui.news
import com.pwnall.pwnger.ui.place
import com.pwnall.pwnger.ui.rows
import com.pwnall.pwnger.ui.within
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uniffi.msgr.Content
import uniffi.msgr.Fate
import uniffi.msgr.Letter
import uniffi.msgr.NoHandle
import uniffi.msgr.Session
import uniffi.msgr.Turned
import uniffi.msgr.Words

/** What the chat reports as read: a letter below the edge of the screen is not. */
class SeenTest {
    private fun letter(seq: Long, content: Content = Content.Text(Words("$seq"), emptyList(), "$seq", null), lasts: Int = 0, due: Long? = null, fate: Fate = Fate.RECEIVED) = Letter(
        seq, seq, false, fate, content, null, 0, 0, lasts, due, emptyList(), emptyList(), false, null, null, false, false, false, null, Turned.NO, null, true,
    )

    @Test
    fun `place of a letter that was overtaken`() {
        val rows = listOf(12L, 10L, 11L, 7L)
        assertEquals(2, rows.place(11, true))
        assertEquals("gone: the one above it", 3, rows.place(9, true))
        assertEquals("a quoted one is not replaced by another", -1, rows.place(9, false))
        assertEquals(-1, rows.place(5, true))
    }

    @Test
    fun `a full field takes nothing from its end`() {
        fun typed(text: String, old: String, from: Int, to: Int = from) =
            TextFieldValue(text, TextRange(text.length - (old.length - to))).within(16, TextFieldValue(old, TextRange(from, to)))
        val name = "Alexandra Taylor"
        assertEquals("the cursor stays", TextFieldValue(name, TextRange(0)), typed("Dr $name", name, 0))
        assertEquals("Dr Taylor", typed("Dr Taylor", "Taylor", 0).text)
        assertEquals("one two three fo", typed("one two three four five", "", 0).text)
        assertEquals("replaced", TextFieldValue("Alexandra McTayl", TextRange(16)), typed("Alexandra McTaylor", name, 10, 16))
        val whole = TextFieldValue("Alexandra McTaylor", TextRange(18)).within(16, TextFieldValue("Taylor", TextRange(0)))
        assertEquals("replaced as a whole", "Alexandra McTayl", whole.text)
        val rain = "🌧".repeat(16)
        assertEquals(TextFieldValue(rain, TextRange(4)), typed("🌧$rain", rain, 4))
    }

    @Test
    fun `a letter is seen by itself`() {
        assertTrue("taller than the screen", crosses(-500, 2000, -8, 800))
        assertFalse("only what stands above it", crosses(-108, 100, -8, 800))
        assertTrue("its first line", crosses(-107, 100, -8, 800))
        assertFalse("no room for the list", crosses(0, 100, -8, -8))
    }

    @Test
    fun `who goes down to new letters`() {
        val five = rows((1L..5L).map { letter(it).copy(outgoing = it == 3L) })
        assertTrue("two bunches one after the other in an empty chat", five.follows(-1, 4))
        assertTrue("a bunch above the end", five.follows(3, 4))
        assertFalse("the person has gone up", five.follows(4, 4))
        assertFalse("deep in a long letter", five.follows(5, Int.MAX_VALUE))
        assertTrue("a post in our own channel", five.follows(4, 40, true))
        assertTrue("our own letter, though another has come right after it", five.follows(2, 40))
        val pinned = rows((1L..5L).map { letter(it).copy(outgoing = it == 5L, content = if (it == 5L) Content.Pinned(1, true) else letter(it).content) })
        assertFalse("we have pinned an old one and look at it", pinned.follows(4, 40))
        assertFalse("the letters after our old one have disappeared", rows((1L..3L).map { letter(it).copy(outgoing = it == 3L) }).follows(4, 40))
        assertFalse("too many have come to find the place", rows((5L..9L).map(::letter)).follows(1, 4))
    }

    @Test
    fun `everything above the bottom edge is read`() {
        // The newest one is at the bottom and comes first.
        val five = rows((1L..5L).map(::letter))
        val seen = setOf(5L, 4L, 3L)
        assertTrue(news(five, listOf(5, 4, 3), emptySet(), null))
        assertFalse("nothing new", news(five, listOf(5, 4, 3), seen, 5))
        assertTrue("scrolled up to one not seen yet", news(five, listOf(4, 3, 2), seen, 5))
        assertFalse("and back a little", news(five, listOf(4, 3), seen, 5))
        assertTrue("the end is lower than before", news(five, listOf(5, 4), seen, 4))
        assertFalse(news(five, emptyList(), emptySet(), null))
        assertTrue("an invitation to a group", news(emptyList(), emptyList(), emptySet(), null))
        assertFalse(news(emptyList(), emptyList(), emptySet(), 0))

        // The time of a disappearing letter starts when its file can be opened.
        fun photo(ready: Boolean, due: Long? = null) = rows(listOf(letter(1, Content.Photo(7, 10, 10, ready), 60, due)))
        assertFalse(news(photo(false), listOf(1), setOf(1), 1))
        assertTrue(news(photo(true), listOf(1), setOf(1), 1))
        assertFalse(news(photo(true, 99), listOf(1), setOf(1), 1))
        fun set(ready: Boolean) = rows(listOf(letter(1, Content.Pack(7, "Cats", 2, ready), 60)))
        assertFalse(news(set(false), listOf(1), setOf(1), 1))
        assertTrue("a set of stickers too", news(set(true), listOf(1), setOf(1), 1))
        val taken = rows(listOf(letter(1, Content.Photo(7, 10, 10, false), 60, fate = Fate.CANCELLED)))
        assertTrue("it will never come", news(taken, listOf(1), setOf(1), 1))
    }

    @Test
    fun `record that appeared by itself keeps the mark and the quote`() {
        val take = object : Take(Session(NoHandle), 1) {
            override suspend fun run() = true
        }
        var asked = 0
        take.stop()
        take.end(After.Send) { Along(null, true).also { asked++ } }
        assertEquals(0, asked)
        assertNull(take.along)
        assertEquals(After.Keep, take.then)
    }
}
