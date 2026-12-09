package com.fanjv.netproxy.feature.kernel.presentation

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SingBoxVisualEditorTest {

    @Test
    fun updateSectionObjectPreservesOtherFieldsAndWrapsSection() {
        val initial = JsonObject(
            mapOf(
                "log" to JsonObject(
                    mapOf(
                        "level" to JsonPrimitive("info"),
                        "timestamp" to JsonPrimitive(true),
                        "custom_extra" to JsonPrimitive("keep-me"),
                    )
                )
            )
        )
        val updated = SingBoxVisualJsonHelper.updateSectionObject(initial, "log") {
            SingBoxVisualJsonHelper.withStringOrRemove(it, "level", "debug")
        }
        assertEquals(setOf("log"), updated.keys)
        val logObj = updated["log"]!!.jsonObject
        assertEquals("debug", logObj["level"]!!.jsonPrimitive.contentOrNull)
        assertEquals(true, logObj["timestamp"]!!.jsonPrimitive.booleanOrNull)
        assertEquals("keep-me", logObj["custom_extra"]!!.jsonPrimitive.contentOrNull)
    }

    @Test
    fun blankStringRemovesOptionalKey() {
        val obj = JsonObject(mapOf("output" to JsonPrimitive("/tmp/a.log"), "level" to JsonPrimitive("warn")))
        val updated = SingBoxVisualJsonHelper.withStringOrRemove(obj, "output", "   ")
        assertNull(updated["output"])
        assertEquals("warn", updated["level"]!!.jsonPrimitive.contentOrNull)
    }

    @Test
    fun moveItemReordersArraySafely() {
        val items = listOf(JsonPrimitive("a"), JsonPrimitive("b"), JsonPrimitive("c"))
        val moved = SingBoxVisualJsonHelper.moveItem(items, 2, 0)
        assertEquals(listOf("c", "a", "b"), moved.map { it.jsonPrimitive.content })
    }

    @Test
    fun parseScalarPreservesTypes() {
        assertEquals(JsonPrimitive(true), SingBoxVisualJsonHelper.parseScalar("true", JsonPrimitive(false)))
        assertEquals(JsonPrimitive(443L), SingBoxVisualJsonHelper.parseScalar("443", JsonPrimitive(80)))
        assertEquals(JsonPrimitive("443"), SingBoxVisualJsonHelper.parseScalar("443", JsonPrimitive("80")))
        assertEquals(JsonPrimitive("hello"), SingBoxVisualJsonHelper.parseScalar(" hello ", null))
    }

    @Test
    fun withStringListDeduplicatesAndRemovesWhenEmpty() {
        val obj = JsonObject(mapOf("domain_suffix" to JsonArray(listOf(JsonPrimitive("a.com")))))
        val added = SingBoxVisualJsonHelper.withStringList(obj, "domain_suffix", listOf("a.com", "b.com", " a.com "))
        assertEquals(listOf("a.com", "b.com"), SingBoxVisualJsonHelper.readStringList(added, "domain_suffix"))
        val cleared = SingBoxVisualJsonHelper.withStringList(added, "domain_suffix", emptyList())
        assertTrue("domain_suffix" !in cleared)
    }

    @Test
    fun itemPrimaryTitleAndSubtitleHandleJsonArrayTagAndObjectResolverWithoutCrashing() {
        val ruleSetWithArrayTag = JsonObject(
            mapOf(
                "tag" to JsonArray(listOf(JsonPrimitive("block"), JsonPrimitive("direct"), JsonPrimitive("proxy"))),
                "type" to JsonPrimitive("local"),
                "format" to JsonPrimitive("source"),
                "path" to JsonArray(listOf(JsonPrimitive("rules/local/block.json"))),
            )
        )
        assertEquals("block, direct, proxy", itemPrimaryTitle(ruleSetWithArrayTag, 0))
        assertEquals("rules/local/block.json", itemSubtitle(ruleSetWithArrayTag))

        val resolverObj = JsonObject(
            mapOf("server" to JsonPrimitive("dns_direct"), "strategy" to JsonPrimitive("prefer_ipv4"))
        )
        assertEquals("dns_direct", SingBoxVisualJsonHelper.displayTextOrNull(resolverObj))
        assertNull(SingBoxVisualJsonHelper.stringOrNull(resolverObj))
        assertNull(SingBoxVisualJsonHelper.booleanOrNull(resolverObj))
    }
}
