package com.raiyan.caltrack.screens

import android.view.View
import com.raiyan.caltrack.MainActivity

// CONTRACT STUB (owner: together agent). TodayScreen (screens agent) calls Together.card(a) in the partner section.
object Together {
    /** The partner card on Today: their progress, nudge buttons, hearts. Returns a View sized to fit a column. */
    fun card(a: MainActivity): View = View(a)
}
