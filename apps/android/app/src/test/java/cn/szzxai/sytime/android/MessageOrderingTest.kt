package cn.szzxai.sytime.android

import cn.szzxai.sytime.android.core.JsonValue
import cn.szzxai.sytime.android.features.community.mergeMessages
import cn.szzxai.sytime.android.features.community.newestFirst
import cn.szzxai.sytime.android.features.community.withReadFlag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageOrderingTest {

    private fun message(id: Int, createdAt: Long): JsonValue =
        JsonValue.parse("""{"id": $id, "created_at": $createdAt, "title": "消息 $id"}""")

    @Test
    fun newestFirstSortsByCreatedAtDescending() {
        val rows = listOf(
            message(id = 1, createdAt = 1_700_000_100),
            message(id = 2, createdAt = 1_700_000_300),
            message(id = 3, createdAt = 1_700_000_200),
        )

        assertEquals(listOf(2, 3, 1), newestFirst(rows).map { it["id"].int })
    }

    @Test
    fun newestFirstBreaksTiesByIdDescending() {
        val rows = listOf(
            message(id = 7, createdAt = 1_700_000_000),
            message(id = 9, createdAt = 1_700_000_000),
            message(id = 8, createdAt = 1_700_000_000),
        )

        assertEquals(listOf(9, 8, 7), newestFirst(rows).map { it["id"].int })
    }

    @Test
    fun mergeMessagesAppendsOlderPageWithoutDuplicates() {
        val loaded = listOf(message(id = 3, createdAt = 1_700_000_300), message(id = 2, createdAt = 1_700_000_200))
        val olderPage = listOf(
            message(id = 2, createdAt = 1_700_000_200),
            message(id = 1, createdAt = 1_700_000_100),
        )

        assertEquals(listOf(3, 2, 1), mergeMessages(loaded, olderPage).map { it["id"].int })
    }

    @Test
    fun mergeMessagesKeepsOrderWhenNothingIsNew() {
        val loaded = listOf(message(id = 2, createdAt = 1_700_000_200))

        assertEquals(loaded, mergeMessages(loaded, emptyList()))
    }

    @Test
    fun withReadFlagOnlyChangesReadField() {
        val row = JsonValue.parse("""{"id": 5, "created_at": 1700000000, "read": false, "title": "审核结果"}""")

        val updated = withReadFlag(row)

        assertTrue(updated["read"].flag)
        assertEquals(5, updated["id"].int)
        assertEquals("审核结果", updated["title"].string)
        assertFalse(row["read"].flag)
    }
}
