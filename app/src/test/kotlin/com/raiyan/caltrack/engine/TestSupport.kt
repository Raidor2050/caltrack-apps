package com.raiyan.caltrack.engine

import org.json.JSONArray
import org.json.JSONObject

/** Test helpers. Health conditions and cheat days are only ever set here, in test code. */
object T {
    /** Resets the in-memory Store (never initialised on the JVM, so nothing is written to disk). */
    fun resetStore(people: List<Person> = Person.defaults(), extra: JSONObject.() -> Unit = {}) {
        val o = JSONObject().put("migratedV2", true)
            .put("people", JSONArray().also { a -> people.forEach { a.put(it.toJson()) } })
        o.extra()
        loadStore(o)
    }
    fun loadStore(o: JSONObject) {
        val m = Store::class.java.getDeclaredMethod("load", JSONObject::class.java)
        m.isAccessible = true
        m.invoke(Store, o)
    }
    fun raiyan() = Person.raiyan()
    fun afra() = Person.afra()
    /** Next date (from today) with the given ISO weekday, 1 Mon .. 7 Sun. */
    fun nextDow(dow: Int, from: Long = Dates.today()): Long { var d = from; while (Cheat.dayOfWeek(d) != dow) d++; return d }
    /** Millis for today at hh:mm, local time. */
    fun at(h: Int, m: Int = 0, day: Long = Dates.today()) = Dates.at(day, h, m)
}
