package dev.revolutions.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

/** Real titles and what ContestNamer should read from each (contest-fixtures.json). */
class ContestFixturesTest {
    private val cases = Json.parseToJsonElement(
        javaClass.getResource("/contest-fixtures.json")!!.readText(),
    ).jsonObject["cases"]!!.jsonArray.map { it.jsonObject }

    @Test fun fixtures() {
        val wrong = cases.mapNotNull { case ->
            val title = case["title"]!!.jsonPrimitive.content
            val expect = case["expect"]!!.takeUnless { it is JsonNull }?.jsonObject?.let { e ->
                fun s(k: String) = e[k]!!.jsonPrimitive.contentOrNull
                fun i(k: String) = e[k]!!.jsonPrimitive.intOrNull
                ContestNamer.ContestEntry(s("contest")!!, i("year"), s("division"), s("round"), i("place"), s("player"))
            }
            val got = ContestNamer.parse(title)
            if (got == expect) null else "$title\n  want $expect\n  got  $got"
        }
        assertEquals(emptyList(), wrong, "${wrong.size} of ${cases.size} fixtures differ")
    }

    @Test fun grouping() {
        val a = ContestNamer.parse("#WYYC2026 1A Final 22nd Place  - Yunfan YANG - World YoYo Contest 2026")!!
        val b = ContestNamer.parse("2026World Final 1A 05 Yunfan Yang")
        assertEquals("world yoyo contest|2026", a.key)
        assertEquals(a.key, b?.key)
        assertEquals("1A", a.style)
        assertEquals("X", ContestNamer.parse("Josiah Pulsifer — 3rd — X Final — 2023 GCR YoYo Contest")!!.style)
        assertEquals(null, ContestNamer.parse("Gavin Ambriz — Pro Division 16th — Spirit Yo-yo Contest 2026")!!.style)
        assertEquals(ContestNamer.playerKey("Jindřich Polívka"), ContestNamer.playerKey("Jindrich  POLIVKA"))
        assertEquals(ContestNamer.playerKey("Tylor McCallumore"), ContestNamer.playerKey("Tylor Mccallumore"))
    }
}
