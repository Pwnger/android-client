package com.pwnall.pwnger

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/**
 * Under which name and icon the app appears in the phone's launcher. The names come from the manifest. [icon] is for
 * notifications, one colour.
 */
enum class Look(val title: Int, val icon: Int, val badge: Int) {
    Own(R.string.app_name, R.drawable.ic_mark, R.mipmap.ic_launcher),
    Notes(R.string.look_notes, R.drawable.ic_edit_note, R.mipmap.look_notes),
    Calculator(R.string.look_calculator, R.drawable.ic_calculate, R.mipmap.look_calculator),
    Weather(R.string.look_weather, R.drawable.ic_partly_cloudy_day, R.mipmap.look_weather),
    ;

    fun door(context: Context) = ComponentName(context.packageName, "com.pwnall.pwnger.$name")
}

val Context.look get() = Look.entries.drop(1).find {
    packageManager.getComponentEnabledSetting(it.door(this)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
} ?: Look.Own

fun Activity.wear(look: Look) {
    // What has been shown so far has the former name on it.
    hushLetters()
    fun put(each: Look, state: Int) = packageManager.setComponentEnabledSetting(each.door(this), state, PackageManager.DONT_KILL_APP)
    // The new icon first: with none at all Android would remove the app from the home screen too.
    put(look, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
    // Together with the old icon Android closes its window and everything in the same task.
    // So we remove the old task ourselves and open the new window in a new one.
    val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION
    finishAndRemoveTask()
    applicationContext.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(look.door(this)).addFlags(flags))
    for (old in Look.entries - look) put(old, PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
    offerSharing(core.settings.share)
}

/** Among the programs one can share with, but only under its own name: a calculator that takes files would give us away. */
fun Context.offerSharing(on: Boolean) {
    val state = if (on && look == Look.Own) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    val door = ComponentName(packageName, "com.pwnall.pwnger.Share")
    if (packageManager.getComponentEnabledSetting(door) != state) packageManager.setComponentEnabledSetting(door, state, PackageManager.DONT_KILL_APP)
}

/** The recent apps list shows the name and icon of the app itself until told otherwise. */
@Suppress("DEPRECATION") // The replacement appeared only in Android 13.
fun Activity.dress() {
    val look = look
    if (look == Look.Own) return
    val title = getString(look.title)
    setTaskDescription(
        if (Build.VERSION.SDK_INT >= 33) ActivityManager.TaskDescription.Builder().setLabel(title).setIcon(look.badge).build()
        else ActivityManager.TaskDescription(title, look.badge),
    )
}
