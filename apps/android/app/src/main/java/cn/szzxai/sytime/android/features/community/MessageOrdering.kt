package cn.szzxai.sytime.android.features.community

import cn.szzxai.sytime.android.core.JsonValue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 消息箱统一按「最新在前」展示。
 *
 * 先比较 created_at，同一秒内的消息再按 id 倒序，避免分页追加后同时间戳的消息顺序抖动。
 */
internal fun newestFirst(messages: List<JsonValue>): List<JsonValue> =
    messages.sortedWith(
        compareByDescending<JsonValue> { it["created_at"].double ?: 0.0 }
            .thenByDescending { it["id"].int },
    )

/**
 * 合并已加载消息与新一页消息，去重后重新排序，保证「加载更早消息」只会追加到列表尾部。
 */
internal fun mergeMessages(current: List<JsonValue>, incoming: List<JsonValue>): List<JsonValue> {
    val seen = current.mapTo(HashSet()) { it["id"].int }
    val fresh = incoming.filter { seen.add(it["id"].int) }
    if (fresh.isEmpty()) return current
    return newestFirst(current + fresh)
}

/**
 * 就地改写单条消息的已读标记，用于「标为已读」后局部刷新，避免整页重新加载把列表拉回顶部。
 */
internal fun withReadFlag(row: JsonValue, read: Boolean = true): JsonValue {
    val obj = row.element as? JsonObject ?: return row
    return JsonValue(JsonObject(obj + ("read" to JsonPrimitive(read))))
}
