package io.legado.app.utils

import android.content.Context

/** Local+ never initializes Firebase or sends analytics to the upstream project. */
object FirebaseManager {
    const val isEnabled: Boolean = false

    fun init(context: Context) = Unit

    fun setEnabled(context: Context, enabled: Boolean) = Unit
}
