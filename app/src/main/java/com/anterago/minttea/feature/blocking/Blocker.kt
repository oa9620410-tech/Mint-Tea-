package com.anterago.minttea.feature.blocking

interface Blocker {
    fun show(packageName: String)
    fun hide()
    val isShowing: Boolean
}
