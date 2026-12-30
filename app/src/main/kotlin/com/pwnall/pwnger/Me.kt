package com.pwnall.pwnger

import android.graphics.Bitmap
import android.media.ThumbnailUtils
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import uniffi.msgr.Session

/** The side of the photo of a person, as the core makes it. */
private const val FACE = 512

/** What a new person says about themselves. It is kept only here, in memory: there is no password yet to lock it away with. */
class Me {
    /** Which page of the first start is on the screen. */
    var step by mutableIntStateOf(0)
    var name by mutableStateOf("")
    var about by mutableStateOf("")
    var photo by mutableStateOf<Bitmap?>(null)
        private set

    /** Takes the middle of it: the rest is never seen, and a big picture need not stay in memory. */
    fun picture(photo: Bitmap?) {
        this.photo = photo?.let { ThumbnailUtils.extractThumbnail(Sketch(it).render(), FACE, FACE) }
    }

    fun tell(session: Session) {
        session.setName(name)
        session.setAbout(about)
        photo?.let { session.setPhoto(jpeg(it)) }
    }
}
