package com.pwnall.pwnger

import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the system hands to a screen reader. */
class SpokenTest : Stage() {
    private fun views(v: View): List<View> = listOf(v) + ((v as? ViewGroup)?.run { (0 until childCount).flatMap { views(getChildAt(it)) } } ?: emptyList())

    /** A row that described itself as a whole would hide the words inside it. */
    private fun heard(): List<String> = screen.runOnUiThread<List<String>> {
        // The only way to the children of a node that does not belong to a real screen.
        val child = AccessibilityNodeInfo::class.java.getMethod("getChildId", Int::class.java)
        views(screen.activity.window.decorView).mapNotNull { it.accessibilityNodeProvider }.flatMap { all ->
            fun walk(id: Int): List<String> {
                val node = all.createAccessibilityNodeInfo(id) ?: return emptyList()
                val inside = (0 until node.childCount).flatMap { walk((child.invoke(node, it) as Long shr 32).toInt()) }
                if (inside.isNotEmpty()) assertNull("$inside", node.contentDescription)
                return listOfNotNull(node.contentDescription, node.text).map { it.toString() }.filter { it.isNotEmpty() } + inside
            }
            walk(View.NO_ID)
        }
    }

    @Test
    fun `a letter and its chat are read out whole`() {
        enter()
        val (friend, me) = meet("Вера")
        core.session.value!!.verify(1, true)
        friend.sendText(me, null, "Привет")
        see("Привет")
        assertTrue(heard().containsAll(listOf("Вера", "Привет")))
        back()
        see("Привет")
        assertTrue(heard().containsAll(listOf("Вера", "Контакт проверен", "Привет")))
    }
}
