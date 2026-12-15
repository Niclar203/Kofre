package io.github.niclar203.kofre.core

import android.content.Context
import androidx.annotation.StringRes
import io.github.niclar203.kofre.R
import java.io.IOException

/** Error that can be shown to the user, in their chosen language. */
open class UserError(@param:StringRes val res: Int, vararg val args: Any, cause: Throwable? = null) :
    IOException("UserError $res ${args.joinToString()}", cause) {
    fun text(context: Context): String = context.getString(res, *args)
}

class CancelledError : UserError(R.string.op_cancelled)

/** Any other exception is summed up without showing technical details. */
fun Throwable.userText(context: Context): String = when (this) {
    is UserError -> text(context)
    is OutOfMemoryError -> context.getString(R.string.err_memory)
    else -> if (message?.contains("ENOSPC") == true) context.getString(R.string.err_no_space) else context.getString(R.string.err_unexpected)
}
