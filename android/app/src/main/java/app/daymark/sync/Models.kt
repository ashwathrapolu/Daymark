package app.daymark.sync

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

fun nowISO(): String = Instant.now().toString()
fun todayISO(): String = LocalDate.now().toString()
fun optionalString(json: JSONObject, name: String): String? =
    if (!json.has(name) || json.isNull(name)) null else json.optString(name).takeIf { it.isNotBlank() }

fun JSONArray.asStrings(): List<String> = (0 until length()).map { optString(it) }

fun <T> List<T>.jsonArray(encode: (T) -> Any): JSONArray = JSONArray().also { out -> forEach { out.put(encode(it)) } }

data class CheckItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val done: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("title", title).put("done", done)
    companion object {
        fun fromJson(json: JSONObject) = CheckItem(
            id = json.optString("id", UUID.randomUUID().toString()),
            title = json.optString("title"),
            done = json.optBoolean("done")
        )
    }
}

data class BoardItem(
    val id: String = UUID.randomUUID().toString(),
    val kind: String = "task",
    val title: String = "",
    val notes: String = "",
    val whenBucket: String = "inbox",
    val startDate: String? = null,
    val deadline: String? = null,
    val projectId: String? = null,
    val areaId: String? = null,
    val tags: List<String> = emptyList(),
    val checklist: List<CheckItem> = emptyList(),
    val completed: Boolean = false,
    val completedAt: String? = null,
    val deleted: Boolean = false,
    val createdAt: String = nowISO(),
    val updatedAt: String? = null,
    val heading: String = "",
    val repeatRule: String = "none",
    val sortOrder: Double = System.currentTimeMillis().toDouble(),
    val revision: Int = 0
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("kind", kind)
        put("title", title)
        put("notes", notes)
        put("whenBucket", whenBucket)
        put("startDate", startDate ?: JSONObject.NULL)
        put("deadline", deadline ?: JSONObject.NULL)
        put("projectId", projectId ?: JSONObject.NULL)
        put("areaId", areaId ?: JSONObject.NULL)
        put("tags", tags.jsonArray { it })
        put("checklist", checklist.jsonArray { it.toJson() })
        put("completed", completed)
        put("completedAt", completedAt ?: JSONObject.NULL)
        put("deleted", deleted)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt ?: JSONObject.NULL)
        put("heading", heading)
        put("repeatRule", repeatRule)
        put("sortOrder", sortOrder)
        put("revision", revision)
    }

    companion object {
        fun fromJson(json: JSONObject): BoardItem {
            val checklistArray = json.optJSONArray("checklist") ?: JSONArray()
            return BoardItem(
                id = json.optString("id", UUID.randomUUID().toString()),
                kind = json.optString("kind", "task"),
                title = json.optString("title"),
                notes = json.optString("notes"),
                whenBucket = json.optString("whenBucket", "inbox"),
                startDate = optionalString(json, "startDate"),
                deadline = optionalString(json, "deadline"),
                projectId = optionalString(json, "projectId"),
                areaId = optionalString(json, "areaId"),
                tags = (json.optJSONArray("tags") ?: JSONArray()).asStrings(),
                checklist = (0 until checklistArray.length()).mapNotNull { checklistArray.optJSONObject(it)?.let(CheckItem::fromJson) },
                completed = json.optBoolean("completed"),
                completedAt = optionalString(json, "completedAt"),
                deleted = json.optBoolean("deleted"),
                createdAt = json.optString("createdAt", nowISO()),
                updatedAt = optionalString(json, "updatedAt"),
                heading = json.optString("heading"),
                repeatRule = json.optString("repeatRule", "none"),
                sortOrder = json.optDouble("sortOrder", 0.0),
                revision = json.optInt("revision")
            )
        }
    }
}

data class PendingOp(
    val opId: String = UUID.randomUUID().toString(),
    val id: String,
    val kind: String,
    val fields: JSONObject
) {
    fun toJson() = JSONObject().put("op_id", opId).put("id", id).put("kind", kind).put("fields", fields)
    companion object {
        fun fromJson(obj: JSONObject) = PendingOp(
            opId = obj.getString("op_id"), id = obj.getString("id"),
            kind = obj.getString("kind"), fields = obj.getJSONObject("fields")
        )
    }
}

fun matchesView(item: BoardItem, selection: String, universe: List<BoardItem>, today: String = todayISO()): Boolean {
    if (item.deleted || item.kind != "task") return false
    if (selection == "logbook") return item.completed
    if (item.completed) return false
    if (selection.startsWith("project:")) return item.projectId == selection.removePrefix("project:")
    if (selection.startsWith("area:")) {
        val area = selection.removePrefix("area:")
        return item.areaId == area || universe.any { it.id == item.projectId && it.areaId == area }
    }
    val due = item.deadline?.let { it <= today } ?: false
    return when (selection) {
        "inbox" -> item.whenBucket == "inbox"
        "today" -> item.whenBucket in listOf("today", "evening") || (item.whenBucket == "scheduled" && (item.startDate ?: "9999") <= today) || due
        "upcoming" -> (item.whenBucket == "scheduled" && (item.startDate ?: "") > today) || ((item.deadline ?: "") > today)
        "anytime" -> item.whenBucket in listOf("anytime", "today", "evening") || (item.whenBucket == "scheduled" && (item.startDate ?: "9999") <= today)
        "someday" -> item.whenBucket == "someday"
        else -> false
    }
}
