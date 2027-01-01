package com.pwnall.pwnger

import android.net.Uri
import java.io.File
import org.junit.Test
import org.robolectric.annotation.Config
import uniffi.msgr.Content
import uniffi.msgr.Source
import uniffi.msgr.StickerPlace

/** Pictures for the page of the app in F-Droid, one set per language: tools/screens.sh lays them into fastlane. */
class ShopTest : Stage() {
    private class Words(val names: List<String>, val lines: List<String>, val group: String, val said: String, val channel: String, val news: String)

    private fun pictures(locale: String, w: Words) {
        enter()
        val (friend, me) = meet(w.names[0])
        val chat = core.talks.value!!.single().id
        val session = core.session.value!!
        session.sendText(chat, null, w.lines[0])
        friend.hears(me, w.lines[0])
        friend.sendText(me, null, w.lines[1])
        see(w.lines[1])
        friend.sendPhoto(me, null, png(sunset(1500, 1000)), false)
        tap(label(R.string.photo_blurred))
        friend.speak(me, 7.0)
        see(label(R.string.play))
        // Love.
        friend.sendSticker(me, null, StickerPlace(Source.Ours(0), 6))
        see(app.getString(R.string.sticker_of, "Love"))
        session.sendText(chat, null, w.lines[2])
        val seq = friend.hears(me, w.lines[2]).seq
        friend.react(me, seq, "🔥")
        see("🔥")
        shot("shop/$locale/2")

        val picture = File(app.cacheDir, "sunset.png").apply { writeBytes(png(sunset(1000, 1300))) }
        tap(label(R.string.attach))
        tap(label(R.string.photo))
        answer(served(picture))
        see(label(R.string.turn))
        shot("shop/$locale/3")
        back()
        see(label(R.string.message))

        back()
        val (other, them) = meet(w.names[1])
        other.sendText(them, null, w.lines[3])
        see(w.lines[3])
        val group = friend.createGroup(w.group, w.names[0])
        friend.callToGroup(group, me)
        val ours = until("the call") { core.talks.value!!.find { it.name == w.group } }.id
        session.joinGroup(ours, w.names[2])
        until("the group") { friend.groups().single().members.takeIf { it.size == 2 } }
        friend.sendText(group, null, w.said)
        until("the word in the group") { session.messages(ours, 9).find { (it.content as? Content.Text)?.text == w.said } }
        val feed = other.createChannel(w.channel)
        other.sendText(feed, null, w.news)
        val follow = session.follow(other.channels().single().link)
        until("the news") { session.messages(follow, 9).find { (it.content as? Content.Text)?.text == w.news } }
        core.visit()
        see(w.news)
        shot("shop/$locale/1")

        tap(label(R.string.add))
        tap(label(R.string.invite))
        type(label(R.string.contact_name), w.names[3])
        tap(label(R.string.create_link))
        see(label(R.string.share))
        shot("shop/$locale/4")
        core.visit()
        tap(label(R.string.link_and_settings))
        tap(label(R.string.nearby))
        shot("shop/$locale/5")
    }

    @Test
    fun russian() = pictures("ru", Words(
        listOf("Борис", "Вера", "Анна", "Глеб"),
        listOf("Доехали?", "Почти! Смотри, какой закат", "Красота! Завтра с вами", "Билеты у меня, встречаемся в шесть"),
        "Поход", "Палатку беру я", "Погода в горах", "Ночью до минус двух, днём ясно",
    ))

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
    fun english() = pictures("en-US", Words(
        listOf("Boris", "Vera", "Anna", "Gleb"),
        listOf("Are you there yet?", "Almost! Look at this sunset", "Beautiful! I am in tomorrow", "I have the tickets, see you at six"),
        "Hiking", "The tent is on me", "Mountain weather", "Down to -2 at night, clear by day",
    ))
}
