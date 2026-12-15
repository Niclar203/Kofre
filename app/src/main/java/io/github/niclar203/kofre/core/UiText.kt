package io.github.niclar203.kofre.core

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/** Text decided outside the screen but translated when shown. */
sealed interface UiText {
    fun text(context: Context): String

    class Res(@param:StringRes private val id: Int, private vararg val args: Any) : UiText {
        override fun text(context: Context): String = context.getString(id, *args)
    }

    class Plural(@param:PluralsRes private val id: Int, private val count: Int) : UiText {
        override fun text(context: Context): String = context.resources.getQuantityString(id, count, count)
    }

    class Problem(private val error: Throwable) : UiText {
        override fun text(context: Context): String = error.userText(context)
    }
}
