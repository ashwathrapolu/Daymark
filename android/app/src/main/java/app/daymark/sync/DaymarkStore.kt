package app.daymark.sync

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

class DaymarkStore(context: Context) {
    private val prefs = context.getSharedPreferences("daymark", Context.MODE_PRIVATE)
    var items: List<BoardItem> by mutableStateOf(emptyList())
        private set
    var syncStatus: String by mutableStateOf("Not connected")
        private set
    var serverURL: String by mutableStateOf(prefs.getString("url", "") ?: "")
        private set
    var token: String by mutableStateOf(prefs.getString("token", "") ?: "")
        private set
    private val pending = mutableListOf<PendingOp>()
    private var syncing = false

    init {
        runCatching {
            val list = JSONArray(prefs.getString("items", "[]") ?: "[]")
            items = (0 until list.length()).mapNotNull { list.optJSONObject(it)?.let(BoardItem::fromJson) }
            val queued = JSONArray(prefs.getString("pending", "[]") ?: "[]")
            (0 until queued.length()).forEach { index ->
                queued.optJSONObject(index)?.let { pending.add(PendingOp.fromJson(it)) }
            }
        }
    }

    private fun persist() {
        prefs.edit()
            .putString("items", items.jsonArray { it.toJson() }.toString())
            .putString("pending", pending.jsonArray { it.toJson() }.toString())
            .apply()
    }

    fun configure(url: String, newToken: String) {
        serverURL = url.trim().removeSuffix("/")
        token = newToken.trim()
        prefs.edit().putString("url", serverURL).putString("token", token).apply()
        syncStatus = "Connecting…"
    }

    fun getProjects() = items.filter { it.kind == "project" && !it.deleted }.sortedBy { it.sortOrder }
    fun getAreas() = items.filter { it.kind == "area" && !it.deleted }.sortedBy { it.sortOrder }
    fun parentName(task: BoardItem): String? = items.firstOrNull { it.id == task.projectId }?.title
        ?: items.firstOrNull { it.id == task.areaId }?.title

    fun newDraft(kind: String = "task", selected: String = "inbox"): BoardItem {
        val whenBucket = when (selected) {
            "today" -> "today"
            "upcoming" -> "scheduled"
            "anytime" -> "anytime"
            "someday" -> "someday"
            else -> if (selected.startsWith("project:") || selected.startsWith("area:")) "anytime" else "inbox"
        }
        return BoardItem(
            kind = kind,
            whenBucket = whenBucket,
            startDate = if (selected == "upcoming") LocalDate.now().plusDays(1).toString() else null,
            projectId = selected.takeIf { it.startsWith("project:") }?.removePrefix("project:"),
            areaId = selected.takeIf { it.startsWith("area:") }?.removePrefix("area:")
        )
    }

    fun save(newItem: BoardItem) {
        val old = items.firstOrNull { it.id == newItem.id }
        val after = newItem.toJson()
        val before = old?.toJson()
        val patch = JSONObject()
        for (key in after.keys()) {
            if (key in setOf("id", "kind", "revision", "updatedAt")) continue
            val left = after.opt(key)
            val right = before?.opt(key)
            if (before == null || JSONObject.valueToString(left) != JSONObject.valueToString(right)) {
                patch.put(key, left)
            }
        }
        if (patch.length() == 0) return
        items = items.filterNot { it.id == newItem.id } + newItem
        pending.add(PendingOp(id = newItem.id, kind = newItem.kind, fields = patch))
        persist()
    }

    fun complete(item: BoardItem) = save(item.copy(
        completed = !item.completed,
        completedAt = if (!item.completed) nowISO() else null
    ))

    fun delete(item: BoardItem) = save(item.copy(deleted = true))

    private fun http(method: String, path: String, payload: JSONObject? = null): JSONObject {
        val connect = URL(serverURL + path).openConnection() as HttpURLConnection
        try {
            connect.requestMethod = method
            connect.connectTimeout = 6000
            connect.readTimeout = 6000
            connect.setRequestProperty("Authorization", "Bearer $token")
            connect.setRequestProperty("Accept", "application/json")
            if (payload != null) {
                connect.doOutput = true
                connect.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connect.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = connect.responseCode
            val raw = (if (code in 200..299) connect.inputStream else connect.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "{}"
            if (code !in 200..299) throw IllegalStateException("Server returned HTTP $code: $raw")
            return JSONObject(raw)
        } finally {
            connect.disconnect()
        }
    }

    suspend fun sync() {
        if (syncing) return
        if (serverURL.isBlank() || token.isBlank()) {
            syncStatus = "Set up Wi-Fi sync"
            return
        }
        syncing = true
        try {
            val outgoing = pending.toList()
            if (outgoing.isNotEmpty()) {
                val body = JSONObject().put("ops", outgoing.jsonArray { it.toJson() })
                withContext(Dispatchers.IO) { http("POST", "/api/ops", body) }
                val acknowledged = outgoing.map { it.opId }.toSet()
                pending.removeAll { it.opId in acknowledged }
                persist()
            }
            val state = withContext(Dispatchers.IO) { http("GET", "/api/state") }
            val fromServer = state.getJSONArray("items")
            val latest = (0 until fromServer.length()).mapNotNull { fromServer.optJSONObject(it)?.let(BoardItem::fromJson) }
                .associateBy { it.id }.toMutableMap()
            // Keep any edits added while the network request was running.
            for (op in pending) {
                val raw = (latest[op.id] ?: BoardItem(id = op.id, kind = op.kind)).toJson()
                for (key in op.fields.keys()) raw.put(key, op.fields.opt(key))
                latest[op.id] = BoardItem.fromJson(raw)
            }
            items = latest.values.toList()
            persist()
            syncStatus = "Synced"
        } catch (error: Exception) {
            syncStatus = "Offline — changes saved on phone"
        } finally {
            syncing = false
        }
    }
}
