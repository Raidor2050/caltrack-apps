package com.raiyan.caltrack.engine

import com.raiyan.caltrack.BuildSecrets
import com.raiyan.caltrack.data.MealType
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class SyncCodecTest {
    private val C = Sync.Codec
    private val k = C.deriveAuto(BuildSecrets.SYNC_KEY)
    @Before fun reset() = T.resetStore()

    private fun ntfyLines(msgs: List<String>, t0: Long = 1_700_000_000L) =
        msgs.mapIndexed { i, m -> JSONObject().put("id", "m$i").put("time", t0 + i).put("event", "message").put("topic", "x").put("message", m).toString() }
            .joinToString("\n")

    @Test fun keysAreStableAndDistinct() {
        assertArrayEquals(k.enc, C.deriveAuto(BuildSecrets.SYNC_KEY).enc)
        assertEquals(k.topicId, C.deriveAuto(" " + BuildSecrets.SYNC_KEY + "\n").topicId)   // whitespace from a secret file
        assertEquals(32, k.enc.size); assertEquals(24, k.topicId.length)
        assertFalse(k.enc.contentEquals(C.deriveAuto("another-secret").enc))
        val p1 = C.derivePrivate("abcd-efgh-jkmn-pqrs", 1000); val p2 = C.derivePrivate("ABCDEFGHJKMNPQRS", 1000)
        assertArrayEquals("formatting doesn't matter", p1.enc, p2.enc)
        assertNotEquals(C.topic(k, "raiyan", false), C.topic(k, "afra", false))
        assertNotEquals(C.topic(k, "raiyan", false), C.topic(k, "raiyan", true))
        assertFalse("the topic must not leak the key", C.topic(k, "raiyan", false).contains(BuildSecrets.SYNC_KEY))
    }

    @Test fun sealOpenRoundTrip() {
        val text = "{\"hello\":\"Afra ❤️ Raiyan\",\"n\":" + "1234567890".repeat(2000) + "}"
        val s = C.seal(k.enc, text, C.AAD_SNAPSHOT)
        assertTrue(s.all { it.isLetterOrDigit() || it == '-' || it == '_' })
        assertEquals(text, C.open(k.enc, s, C.AAD_SNAPSHOT))
        assertNotEquals("random IV", s, C.seal(k.enc, text, C.AAD_SNAPSHOT))
        assertEquals("", C.open(k.enc, C.seal(k.enc, "", C.AAD_SNAPSHOT), C.AAD_SNAPSHOT))
    }

    @Test fun wrongKeyOrTamperingFailsCleanly() {
        val s = C.seal(k.enc, "secret stuff", C.AAD_SNAPSHOT)
        assertNull(C.open(C.deriveAuto("not-the-key").enc, s, C.AAD_SNAPSHOT))
        assertNull("snapshot can't be replayed as a nudge", C.open(k.enc, s, C.AAD_NUDGE))
        assertNull(C.open(k.enc, s.dropLast(5), C.AAD_SNAPSHOT))                     // truncated
        val flipped = s.substring(0, 20) + (if (s[20] == 'A') 'B' else 'A') + s.substring(21)
        assertNull(C.open(k.enc, flipped, C.AAD_SNAPSHOT))                           // tampered
        for (junk in listOf("", "x", "!!!!", "%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%", "A".repeat(10), "A".repeat(100), "😀😀😀"))
            assertNull("junk '$junk'", C.open(k.enc, junk, C.AAD_SNAPSHOT))
        assertNull(C.openNudge(k.enc, "CT2N|garbage")); assertNull(C.openNudge(k.enc, s))
        assertNull("wrong key size", C.open(ByteArray(5), s, C.AAD_SNAPSHOT))
    }

    @Test fun gzipBombIsCapped() {
        val big = "a".repeat(C.MAX_PLAIN + 10)
        assertNull(C.open(k.enc, C.seal(k.enc, big, C.AAD_SNAPSHOT), C.AAD_SNAPSHOT))
    }

    @Test fun chunkAndAssemble() {
        val body = C.seal(k.enc, "x".repeat(50_000) + java.util.UUID.randomUUID(), C.AAD_SNAPSHOT) + C.randomId(9000)
        val parts = C.chunk(body, "abcdEFGH12")
        assertTrue(parts.size > 1); assertTrue(parts.all { it.length <= C.CHUNK + 40 })
        val shuffled = parts.shuffled(java.util.Random(4))
        val older = C.chunk("OLD", "olderGroup")
        val msgs = C.parseNtfy(ntfyLines(older, 1_600_000_000L) + "\n" + ntfyLines(shuffled))
        val groups = C.assemble(msgs)
        assertEquals(listOf("abcdEFGH12", "olderGroup"), groups.map { it.id })
        assertEquals(body, groups[0].body); assertEquals("OLD", groups[1].body)
        // Missing part: the group is dropped, the older complete one is still there.
        val missing = C.assemble(C.parseNtfy(ntfyLines(parts.drop(1)) + "\n" + ntfyLines(older, 1)))
        assertEquals(listOf("olderGroup"), missing.map { it.id })
        assertEquals(1, C.chunk("", "emptyBody1").size)
        assertEquals("", C.assemble(C.parseNtfy(ntfyLines(C.chunk("", "emptyBody1"))))[0].body)
    }

    @Test fun garbageRelayInputNeverThrows() {
        val lines = listOf("", "not json", "{}", "{\"event\":\"keepalive\"}", "{\"event\":\"open\"}", "[1,2]",
            JSONObject().put("event", "message").put("message", "CT2|id|x|y|z").toString(),
            JSONObject().put("event", "message").put("message", "CT2|ab|0|1|p").toString(),           // id too short
            JSONObject().put("event", "message").put("message", "CT2|abcd|5|2|p").toString(),         // index out of range
            JSONObject().put("event", "message").put("message", "CT2|abcd|0|999|p").toString(),       // too many parts
            JSONObject().put("event", "message").put("message", "CT2|abcd|0|2|p").toString(),
            JSONObject().put("event", "message").put("message", "CT2|abcd|1|3|q").toString(),         // inconsistent n
            JSONObject().put("event", "message").put("message", "CT2|bad id!|0|1|p").toString(),
            JSONObject().put("event", "message").put("message", "CT1|abcd1234|0|1|p").toString(),     // 1.2.x format
            JSONObject().put("event", "message").put("message", 42).toString(),
            "{\"event\":\"message\"", "\u0000\u0001")
        val msgs = C.parseNtfy(lines.joinToString("\n"))
        assertTrue(C.assemble(msgs).isEmpty())
        val rnd = java.util.Random(1)
        repeat(300) {
            val b = ByteArray(rnd.nextInt(400)).also { rnd.nextBytes(it) }
            val s = String(b, Charsets.ISO_8859_1)
            C.assemble(C.parseNtfy(s)); C.open(k.enc, s, C.AAD_SNAPSHOT)
            Sync.Merge.decode(s, "afra", "raiyan", null, System.currentTimeMillis())
            Sync.Merge.decodeNudge(s, "afra", "raiyan", System.currentTimeMillis())
        }
    }

    /** Afra's app's snapshot, end to end through seal/chunk/relay/assemble/open/decode, merged into Raiyan's store. */
    @Test fun partnerMergeLeavesOwnFieldsUntouched() {
        val now = System.currentTimeMillis(); val today = Dates.today(); val t = T.at(12)
        Store.addLog(LogEntry(personId = "raiyan", timeMillis = t, meal = MealType.LUNCH, foodId = null, name = "Mine", emoji = "🍛", grams = 300, kcal = 600))
        Store.addWater("raiyan", 400, t)
        Store.addGoal(Goal(id = "raiyan:g", personId = "raiyan", kind = GoalKind.WATER_DAYS, target = 5f))
        Store.updatePerson(Store.person("raiyan").apply { weightKg = 80f; conditions = setOf(Person.IBS) })
        CookOffs.setDish(today, "raiyan", "Kacchi"); CookOffs.rate(today, "raiyan", 4)
        val mine = Store.person("raiyan").toJson().toString()
        val afra = T.afra().apply { weightKg = 57f; cheatDays = setOf(5) }
        val snap = JSONObject().put("v", 2).put("from", "afra").put("at", now).put("fromDay", today - 29)
            .put("person", afra.toJson())
            .put("log", JSONArray()
                .put(LogEntry(personId = "afra", timeMillis = t, meal = MealType.LUNCH, foodId = null, name = "Hers", emoji = "🥗", grams = 200, kcal = 350).toJson())
                .put(LogEntry(personId = "raiyan", timeMillis = t, meal = MealType.DINNER, foodId = null, name = "Injected", emoji = "😈", grams = 1, kcal = 9999).toJson())
                .put(LogEntry(personId = "afra", timeMillis = now + 30L * 86_400_000L, meal = MealType.DINNER, foodId = null, name = "Future", emoji = "🔮", grams = 1, kcal = 1).toJson()))
            .put("water", JSONArray().put(WaterEntry(personId = "afra", timeMillis = t, ml = 750).toJson()).put(WaterEntry(personId = "afra", timeMillis = t, ml = 99_999).toJson()))
            .put("goals", JSONArray().put(Goal(id = "afra:g", personId = "afra", kind = GoalKind.KCAL_DAYS, target = 4f).toJson())
                .put(Goal(id = "raiyan:evil", personId = "raiyan", kind = GoalKind.KCAL_DAYS, target = 1f).toJson()))
            .put("cookOffs", JSONArray().put(CookOff(today, mutableMapOf("afra" to "Lasagne", "raiyan" to "Overwritten?"), mutableMapOf("afra" to 5, "raiyan" to 1)).toJson()))
            .put("nudges", JSONArray().put(Nudge("n1", "afra", "raiyan", NudgeKind.LOVE, now - 1000).toJson(false)))
        // Afra's phone -> relay -> Raiyan's phone
        val wire = C.parseNtfy(ntfyLines(C.chunk(C.seal(k.enc, snap.toString(), C.AAD_SNAPSHOT), C.randomId())))
        val text = C.open(k.enc, C.assemble(wire).single().body, C.AAD_SNAPSHOT)!!
        assertNull("a snapshot that claims to be from me is ignored", Sync.Merge.decode(text, "raiyan", "afra", null, now))
        val s = Sync.Merge.decode(text, "afra", "raiyan", Store.person("afra"), now)!!
        assertEquals(1, s.log!!.size); assertEquals("Hers", s.log!![0].name)
        assertEquals(listOf(750), s.water!!.map { it.ml })
        assertEquals(listOf("afra:g"), s.goals!!.map { it.id })
        assertEquals(1, s.nudges!!.size)
        Store.replacePartnerData("afra", s.fromDay, s.log, s.water, s.workouts, s.weights, s.person, s.goals, s.expenses, "afra:")
        Store.mergePartnerCookOffs("afra", s.fromDay, s.cookOffs!!)
        // own data untouched
        assertEquals(mine, Store.person("raiyan").toJson().toString())
        assertEquals(600, Store.totalsFor("raiyan", today).kcal); assertEquals(400, Store.totalsFor("raiyan", today).waterMl)
        assertTrue(Store.goals.any { it.id == "raiyan:g" }); assertFalse(Store.goals.any { it.id == "raiyan:evil" })
        val c = CookOffs.forDay(today)!!
        assertEquals("Kacchi", c.dishes["raiyan"]); assertEquals(4, c.ratings["raiyan"])
        // partner data in
        assertEquals("Lasagne", c.dishes["afra"]); assertEquals(5, c.ratings["afra"])
        assertEquals(350, Store.totalsFor("afra", today).kcal); assertEquals(750, Store.totalsFor("afra", today).waterMl)
        assertEquals(57f, Store.person("afra").weightKg, 0.01f); assertEquals(setOf(5), Store.person("afra").cheatDays)
        assertEquals("color stays this phone's choice", 1, Store.person("afra").colorIndex)
    }

    @Test fun olderPartnerSnapshotKeepsKnownFields() {
        val now = System.currentTimeMillis()
        val known = T.afra().apply { conditions = setOf(Person.LACTOSE); fastEnabled = true; cheatDays = setOf(6) }
        val v121person = JSONObject(T.afra().toJson().toString()).apply { remove("conditions"); remove("fastEnabled"); remove("eatStartHour"); remove("eatEndHour"); remove("cheatDays") }
        val old = JSONObject().put("v", 1).put("from", "afra").put("at", now).put("person", v121person)
        val s = Sync.Merge.decode(old.toString(), "afra", "raiyan", known, now)!!
        assertEquals(setOf(Person.LACTOSE), s.person!!.conditions); assertTrue(s.person!!.fastEnabled); assertEquals(setOf(6), s.person!!.cheatDays)
        assertNull("not sent = keep ours", s.log); assertNull(s.cookOffs); assertNull(s.nudges)
        // NaN / absurd profile values are clamped
        val weird = JSONObject(T.afra().toJson().toString()).put("weightKg", 9999.0).put("heightCm", -5.0).put("ageYears", 400).put("name", "  ")
        val p = Sync.Merge.decode(JSONObject().put("from", "afra").put("at", now).put("person", weird).toString(), "afra", "raiyan", null, now)!!.person!!
        assertEquals(350f, p.weightKg, 0f); assertEquals(100f, p.heightCm, 0f); assertEquals(110, p.ageYears); assertEquals("Afra", p.name)
        assertNull(Sync.Merge.decode("{\"from\":\"afra\"}", "afra", "raiyan", null, now))   // no timestamp
    }

    @Test fun mergeRules() {
        assertTrue(Sync.Merge.shouldApply(2, 1)); assertFalse(Sync.Merge.shouldApply(1, 1))
        assertTrue(Sync.Merge.takeTheirs(5, 4)); assertFalse(Sync.Merge.takeTheirs(0, 0)); assertFalse(Sync.Merge.takeTheirs(4, 5))
        assertEquals(100L, Sync.Merge.clampFromDay(5, 160)); assertEquals(160L, Sync.Merge.clampFromDay(999, 160))
    }
}
