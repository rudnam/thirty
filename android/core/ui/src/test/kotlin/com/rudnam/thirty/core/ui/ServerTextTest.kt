package com.rudnam.thirty.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.util.Locale

class ServerTextTest {
    private val ja = Locale.JAPANESE

    @Test
    fun `known messages are translated, patterns too, and English starts with a capital`() {
        assertEquals("見つかりません", ServerText.translate("not found", ja))
        assertEquals("パスワードは10〜256文字にしてください", ServerText.translate("password must be 10 to 256 characters", ja))
        assertEquals("やることは1〜140文字にしてください", ServerText.translate("what you'll do must be 1 to 140 characters", ja))
        assertEquals("something new", ServerText.translate("something new", ja))
        assertEquals("Not found", ServerText.translate("not found", Locale.ENGLISH))
    }

    /** A message both tables have (web/src/locales/ja.ts, jaServer) is translated the same way in both. */
    @Test
    fun `the table agrees with the website's`() {
        val source = File("../../../web/src/locales/ja.ts").readText()
        val block = source.substring(source.indexOf("export const jaServer")).substringBefore("\n} as const")
        val entry = Regex("""^\s*(['"])((?:\\.|(?!\1).)*)\1\s*:\s*\n?\s*(['"])((?:\\.|(?!\3).)*)\3,""", RegexOption.MULTILINE)
        val website = entry.findAll(block).associate { m ->
            m.groupValues[2].replace("\\'", "'").replace("\\\"", "\"") to m.groupValues[4].replace("\\'", "'").replace("\\\"", "\"")
        }
        val shared = website.keys intersect ServerText.JA.keys
        assertEquals(website.filterKeys { it in shared }, ServerText.JA.filterKeys { it in shared })
        // The account's messages, at least, are in both.
        assertEquals(true, shared.size >= 10)
    }
}
