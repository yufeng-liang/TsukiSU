package com.sukisu.ultra.ai.local.tools

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

// 列表解析单测：只有 entityType=feed 或 id>0 的对象才算动态，
// product / topic / user / ad 这类实体 id 常为 0，过去会变成 id=0、链接 /feed/0 的假动态
class CoolapkFormatFeedListTest {

    private fun obj(vararg pairs: Pair<String, JsonElement>): JsonObject = JsonObject(pairs.toMap())

    private fun feed(id: Long): JsonObject = obj(
        "id" to JsonPrimitive(id),
        "entityType" to JsonPrimitive("feed"),
    )

    @Test
    fun dropsNonFeedEntitiesAndCardsWithoutFeeds() {
        val payload = JsonArray(
            listOf<JsonElement>(
                feed(1),
                obj("id" to JsonPrimitive(0), "entityType" to JsonPrimitive("product")),
                obj("id" to JsonPrimitive(9), "entityType" to JsonPrimitive("topic")),
                obj("id" to JsonPrimitive(0), "entityType" to JsonPrimitive("feed")),
                obj("id" to JsonPrimitive(5)),
                obj("id" to JsonPrimitive(0)),
            )
        )
        val (items, fill, dropped) = CoolapkFormat.parseFeedList(payload)
        assertEquals(6, fill)
        assertEquals(2, items.size)
        assertEquals(4, dropped)
        assertEquals(1L, CoolapkFormat.long(items[0], "id"))
    }

    @Test
    fun expandsFeedInsideCard() {
        val card = obj(
            "entityType" to JsonPrimitive("card"),
            "entities" to JsonArray(
                listOf<JsonElement>(
                    feed(11),
                    obj("id" to JsonPrimitive(0), "entityType" to JsonPrimitive("ad")),
                )
            ),
        )
        val (items, fill, dropped) = CoolapkFormat.parseFeedList(JsonArray(listOf<JsonElement>(card)))
        assertEquals(1, fill)
        assertEquals(1, items.size)
        assertEquals(1, dropped)
        assertEquals(11L, CoolapkFormat.long(items[0], "id"))
    }

    @Test
    fun nonArrayPayloadYieldsEmpty() {
        val (items, fill, dropped) = CoolapkFormat.parseFeedList(JsonObject(emptyMap()))
        assertEquals(0, items.size)
        assertEquals(0, fill)
        assertEquals(0, dropped)
    }
}