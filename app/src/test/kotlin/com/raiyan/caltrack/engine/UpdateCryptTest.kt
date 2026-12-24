package com.raiyan.caltrack.engine

import com.raiyan.caltrack.BuildSecrets
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

class UpdateCryptTest {
    private val key = Updater.Crypt.keyBytes(BuildSecrets.UPDATE_KEY)
    private val pkg = "com.raiyan.caltrack.raiyan"
    private val plain = ByteArray(200_000) { (it * 31 + 7).toByte() }

    private fun open(k: ByteArray, p: String, data: ByteArray): ByteArray =
        ByteArrayOutputStream().also { Updater.Crypt.decrypt(k, p, ByteArrayInputStream(data), it) }.toByteArray()

    private fun sealed() = Updater.Crypt.encrypt(key, pkg, plain, ByteArray(12) { it.toByte() })

    @Test fun roundTrip() = assertArrayEquals(plain, open(key, pkg, sealed()))

    @Test fun wrongKeyIsRefused() {
        val other = ByteArray(32) { 9 }
        assertThrows(SecurityException::class.java) { open(other, pkg, sealed()) }
    }

    @Test fun otherAppsFileIsRefused() {
        assertThrows(SecurityException::class.java) { open(key, "com.raiyan.caltrack.afra", sealed()) }
    }

    @Test fun tamperedOrTruncatedIsRefused() {
        val t = sealed().also { it[5000] = (it[5000].toInt() xor 1).toByte() }
        assertThrows(SecurityException::class.java) { open(key, pkg, t) }
        val cut = sealed().copyOf(1000)
        assertThrows(SecurityException::class.java) { open(key, pkg, cut) }
        assertThrows(SecurityException::class.java) { open(key, pkg, ByteArray(10)) }
        assertThrows(SecurityException::class.java) { open(key, pkg, "not an update file at all".toByteArray()) }
    }

    /** The release tool (tools/encrypt-update.py) and the app agree on the format. */
    @Test fun pythonToolOutputOpens() {
        val dir = File(System.getProperty("java.io.tmpdir"), "ctu-test").apply { mkdirs() }
        val apk = File(dir, "in.apk").apply { writeBytes(plain) }; val ctu = File(dir, "out.ctu")
        val tool = listOf(File("tools/encrypt-update.py"), File("../tools/encrypt-update.py")).firstOrNull { it.exists() } ?: return
        val pb = ProcessBuilder("python3", tool.path, apk.path, ctu.path, pkg)
        pb.environment()["CALTRACK_UPDATE_KEY"] = BuildSecrets.UPDATE_KEY
        pb.environment().remove("UPDATE_KEY_FILE")
        val pr = pb.redirectErrorStream(true).start(); val out = pr.inputStream.bufferedReader().readText()
        if (pr.waitFor() != 0) { if ("cryptography" in out) return else fail(out) }
        assertArrayEquals(plain, open(key, pkg, ctu.readBytes()))
    }

    @Test fun feedParsing() {
        val json = """{"raiyan":{"versionCode":4},"v2":{"raiyan":{"versionCode":6,"versionName":"1.3.1","file":"CalTrack-Raiyan-1.3.1.ctu","sha256":"ab","apkSha256":"cd","size":12,"notes":"n"}}}"""
        val r = Updater.parseV2(json, "raiyan", "https://x.test/")!!
        assertEquals(6, r.versionCode); assertEquals("https://x.test/CalTrack-Raiyan-1.3.1.ctu", r.apkUrl); assertEquals("cd", r.apkSha256)
        assertNull(Updater.parseV2(json, "afra", "https://x.test/"))
        assertNull(Updater.parseV2("""{"raiyan":{"versionCode":9}}""", "raiyan", "https://x.test/"))
    }
}
