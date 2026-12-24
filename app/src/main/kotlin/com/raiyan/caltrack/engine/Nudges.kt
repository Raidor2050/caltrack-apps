package com.raiyan.caltrack.engine

import android.content.Context

// CONTRACT STUB (owner: sync agent). Signatures below are shared with the screens and "together" agents: keep them.
enum class NudgeKind(val emoji: String, val title: String) {
    LOVE("❤️", "I love you"), WATER("💧", "Drink some water"), MEAL("🍽️", "Time to eat"),
    MOVE("🏃", "Let's move"), CHEER("🎉", "Proud of you"), HUG("🤗", "Sending a hug")
}
data class Nudge(val id: String, val from: String, val to: String, val kind: NudgeKind, val at: Long, var seen: Boolean = false)

object Nudges {
    /** Gentle rate limit: false while this kind is cooling down. */
    fun canSend(kind: NudgeKind, now: Long = System.currentTimeMillis()): Boolean = true
    /** Milliseconds until [kind] can be sent again (0 when it can). */
    fun cooldownLeft(kind: NudgeKind, now: Long = System.currentTimeMillis()): Long = 0L
    /** Sends a nudge to the partner over sync. [done] runs on the main thread with (sent, short message). Never throws. */
    fun send(ctx: Context, kind: NudgeKind, done: ((Boolean, String) -> Unit)? = null) { done?.invoke(false, "Not ready yet") }
    /** Nudges received from the partner, newest first. */
    fun received(): List<Nudge> = emptyList()
    fun sent(): List<Nudge> = emptyList()
    fun unseen(): List<Nudge> = emptyList()
    fun markSeen(id: String) {}
    /** A kind worth suggesting right now, from the partner's day (missed meal, low water), or null. */
    fun suggested(now: Long = System.currentTimeMillis()): NudgeKind? = null
    /** Called on the main thread whenever a nudge arrives or is sent. */
    fun addListener(l: () -> Unit) {}
    fun removeListener(l: () -> Unit) {}
    /** Intent extra set on the activity intent when a nudge notification is tapped. Value: nudge id. */
    const val EXTRA_NUDGE = "com.raiyan.caltrack.NUDGE_ID"
}
