package com.pwnall.pwnger

import android.net.Uri
import java.io.File
import org.junit.Test
import org.robolectric.annotation.Config
import uniffi.msgr.Content
import uniffi.msgr.Listed
import uniffi.msgr.Session
import uniffi.msgr.Source
import uniffi.msgr.StickerPlace

/** Pictures for the page of the app in F-Droid, where tools/screens.sh lays them; the same way through the app in its other languages. */
class ShopTest : Stage() {
    private class Words(val names: List<String>, val lines: List<String>, val group: String, val said: String, val channel: String, val news: String)

    private fun pictures(folder: String, w: Words) {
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
        shot("$folder/2")

        val picture = File(app.cacheDir, "sunset.png").apply { writeBytes(png(sunset(1000, 1300))) }
        tap(label(R.string.attach))
        tap(label(R.string.photo))
        answer(served(picture))
        see(label(R.string.turn))
        shot("$folder/3")
        back()
        see(label(R.string.message))

        back()
        crowd(friend, me, w)
        shot("$folder/1")

        tap(label(R.string.add))
        tap(label(R.string.invite))
        type(label(R.string.contact_name), w.names[3])
        tap(label(R.string.create_link))
        see(label(R.string.share))
        shot("$folder/4")
        core.visit()
        tap(label(R.string.link_and_settings))
        tap(label(R.string.nearby))
        shot("$folder/5")
    }

    /** A second person, a group and a channel for the list of chats. */
    private fun crowd(friend: Session, me: Long, w: Words) {
        val session = core.session.value!!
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
    }

    /** What README and the page in F-Droid show: the chats, what "+" offers, a conversation in two parts, the settings. */
    private fun sea(folder: String, w: Words, hi: List<String>) {
        enter()
        val (friend, me) = meet(w.names[0])
        val chat = core.talks.value!!.single().id
        val session = core.session.value!!
        // The beach of Lloret de Mar, by PaddyBriggs, in the public domain.
        val beach = javaClass.getResource("/lloret.jpg")!!.readBytes()
        session.verify(chat, true)
        fun hear(what: (Content) -> Boolean) = until("the letter") { session.messages(chat, 50).find { !it.outgoing && what(it.content) } }
        fun both(ours: Boolean, text: String) {
            if (ours) { session.sendText(chat, null, text); friend.hears(me, text) } else { friend.sendText(me, null, text); see(text) }
        }
        both(false, hi[0])
        both(true, hi[1])
        both(false, hi[2])
        // OK.
        session.sendSticker(chat, null, StickerPlace(Source.Ours(0), 2))
        friend.react(me, friend.hears(me) { it.content is Content.Sticker }.seq, "❤️")
        both(true, hi[3])
        both(false, hi[4])
        friend.sendPhoto(me, null, beach, false)
        tap(label(R.string.photo_blurred))
        friend.sendSpot(me, null, 41.6994, 2.8480, 8, false)
        hear { it is Content.Spot }
        see("❤️")
        shot("$folder/3")

        both(true, hi[5])
        session.sendList(chat, null, Listed("", hi.subList(6, 8)))
        val list = friend.hears(me) { it.content is Content.Checklist }
        friend.tick(me, list.seq, 1, true)
        // Words and pauses, as in speech.
        val loud = listOf(2, 9, 6, 12, 4, 8, 1, 7, 13, 10, 5, 9, 3, 1, 6, 11, 8, 14, 9, 4, 7, 2, 10, 12, 6, 8, 3, 9, 5, 1, 7, 10, 4, 6, 2)
        friend.speak(me, 37.0, sound = tone(37.0) { loud[it / 17_000 % loud.size] / 14.0 })
        val voice = hear { it is Content.Voice && it.ready }
        session.react(chat, voice.seq, "🔥")
        session.sendPhoto(chat, null, beach, true)
        friend.hears(me) { it.content is Content.Photo }
        see("🔥")
        // The bubble reads the sound to draw it, and that began earlier than this.
        repeat(2) { waves(session.voice((voice.content as Content.Voice).blob)) }
        shot("$folder/4")

        back()
        crowd(friend, me, w)
        shot("$folder/1")
        tap(label(R.string.add))
        see(label(R.string.new_story))
        shot("$folder/2")
        tap(label(R.string.close))
        gone(label(R.string.new_story))
        tap(label(R.string.link_and_settings))
        tap(label(R.string.settings))
        shot("$folder/5")
    }

    private val english = Words(
        listOf("Boris", "Vera", "Anna", "Gleb"),
        listOf("Are you there yet?", "Almost! Look at this sunset", "Beautiful! I am in tomorrow", "I have the tickets, see you at six"),
        "Hiking", "The tent is on me", "Mountain weather", "Down to -2 at night, clear by day",
    )

    @Test
    @Config(qualifiers = "ru-w448dp-h997dp-xxhdpi")
    fun russian() = sea("shop/ru", Words(
        listOf("Борис", "Вера", "Анна", "Глеб"),
        listOf("Доехали?", "Почти! Смотри, какой закат", "Красота! Завтра с вами", "Билеты у меня, встречаемся в шесть"),
        "Поход", "Палатку беру я", "Погода в горах", "Ночью до минус двух, днём ясно",
    ), listOf("Привет!", "Привет", "Как дела?", "У тебя как?", "Супер! Поедем на море?", "Окей! Но вот список сразу:", "Деньги", "Хорошее настроение"))

    @Test
    @Config(qualifiers = "en-rUS-w448dp-h997dp-xxhdpi")
    fun english() = sea("shop/en-US", english, listOf("Hi!", "Hi", "How are you?", "And you?", "Great! Shall we go to the sea?", "Okay! But here is the list first:", "Money", "A good mood"))

    @Test
    @Config(qualifiers = "es-w411dp-h891dp-xxhdpi")
    fun spanish() = pictures("languages/es", Words(
        listOf("Bruno", "Vera", "Ana", "Diego"),
        listOf("¿Ya llegaron?", "¡Casi! Mira qué atardecer", "¡Precioso! Mañana voy con ustedes", "Tengo los boletos, nos vemos a las seis"),
        "Excursión", "La tienda la llevo yo", "El tiempo en la montaña", "Hasta -2 de noche, despejado de día",
    ))

    @Test
    @Config(qualifiers = "hi-w411dp-h891dp-xxhdpi")
    fun hindi() = pictures("languages/hi", Words(
        listOf("विक्रम", "मीरा", "अनन्या", "रोहन"),
        listOf("पहुँच गए क्या?", "बस पहुँचने वाले हैं! यह सूर्यास्त देखो", "बहुत सुंदर! कल मैं भी आ रही हूँ", "टिकट मेरे पास हैं, छह बजे मिलते हैं"),
        "ट्रेकिंग", "टेंट मैं लाऊँगा", "पहाड़ों का मौसम", "रात में -2 तक, दिन में आसमान साफ़",
    ))

    @Test
    @Config(qualifiers = "ar-w411dp-h891dp-xxhdpi")
    fun arabic() = pictures("languages/ar", Words(
        listOf("سامي", "نور", "ليلى", "كريم"),
        listOf("هل وصلتم؟", "تقريبًا! انظري إلى هذا الغروب", "ما أجمله! سأنضم إليكم غدًا", "التذاكر معي، نلتقي في السادسة"),
        "رحلة جبلية", "الخيمة عليّ", "طقس الجبال", "حتى -2 ليلًا، وصحو نهارًا",
    ))

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h891dp-xxhdpi")
    fun chinese() = pictures("languages/zh-rCN", Words(
        listOf("李伟", "王芳", "安娜", "张强"),
        listOf("你们到了吗？", "快到了！看这日落", "太美了！明天我也去", "票在我这里，六点见"),
        "徒步", "帐篷我来带", "山区天气", "夜间最低 -2 度，白天晴",
    ))

    // In the others only the texts of the program matter.
    @Test
    @Config(qualifiers = "fr-w411dp-h891dp-xxhdpi")
    fun french() = pictures("languages/fr", english)

    @Test
    @Config(qualifiers = "pt-w411dp-h891dp-xxhdpi")
    fun portuguese() = pictures("languages/pt", english)

    @Test
    @Config(qualifiers = "uk-w411dp-h891dp-xxhdpi")
    fun ukrainian() = pictures("languages/uk", english)

    @Test
    @Config(qualifiers = "cs-w411dp-h891dp-xxhdpi")
    fun czech() = pictures("languages/cs", english)

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    fun german() = pictures("languages/de", english)

    @Test
    @Config(qualifiers = "vi-w411dp-h891dp-xxhdpi")
    fun vietnamese() = pictures("languages/vi", english)

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun japanese() = pictures("languages/ja", english)

    @Test
    @Config(qualifiers = "sw-w411dp-h891dp-xxhdpi")
    fun swahili() = pictures("languages/sw", english)

    @Test
    @Config(qualifiers = "it-w411dp-h891dp-xxhdpi")
    fun italian() = pictures("languages/it", english)
}
