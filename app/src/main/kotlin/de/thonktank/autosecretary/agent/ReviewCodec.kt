package de.thonktank.autosecretary.agent

import android.os.Bundle
import android.util.Base64
import de.thonktank.autosecretary.TaskEditorDraft
import de.thonktank.autosecretary.domain.model.AgentTaskOperation.Kind
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Versioned pending form, kept distinct from historical executable proposals. */
object ReviewCodec {
    private const val PREFIX = "review-1:"
    @JvmStatic fun isReview(text: String) = text.startsWith(PREFIX)

    @JvmStatic fun encode(value: AssistantReview): String {
        val rows = JSONArray()
        for (row in value.rows) {
            rows.put(JSONObject().put("kind", row.kind.name).put("source", row.source)
                .put("draft", write(row.draft.toBundle()))
                .put("original", row.original?.let { write(it.toBundle()) })
                .put("target", row.target).put("fingerprint", row.fingerprint)
                .put("questions", JSONArray(row.questions)).put("selected", row.selected)
                .put("duplicate", row.duplicate).put("allowed", row.allowDuplicate)
                .put("choices", JSONArray(row.choices)).put("fields", row.pendingFields))
        }
        val text = JSONObject().put("id", value.id).put("revision", value.revision).put("rows", rows).toString()
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(text.toByteArray()) }
        val payload = PREFIX + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        require(payload.length <= 1_000_000) { "Die Vorschau ist zu groß. Bitte teile den Auftrag auf." }
        return payload
    }

    @JvmStatic fun decode(payload: String): AssistantReview {
        require(isReview(payload))
        val data = Base64.decode(payload.substring(PREFIX.length), Base64.NO_WRAP)
        val root = JSONObject(GZIPInputStream(data.inputStream()).bufferedReader().use { it.readText() })
        val rows = root.getJSONArray("rows")
        return AssistantReview(root.getString("id"), root.getInt("revision"), List(rows.length()) { i ->
            val row = rows.getJSONObject(i)
            fun list(key: String) = row.getJSONArray(key).let { values -> List(values.length()) { values.getString(it) } }
            ReviewRow(Kind.valueOf(row.getString("kind")), row.getString("source"),
                TaskEditorDraft.fromBundle(read(row.getJSONObject("draft"))),
                row.optJSONObject("original")?.let { TaskEditorDraft.fromBundle(read(it)) },
                row.optString("target").ifEmpty { null }, row.optString("fingerprint").ifEmpty { null },
                list("questions"), row.getBoolean("selected"), row.getBoolean("duplicate"),
                row.getBoolean("allowed"), list("choices"), row.getString("fields"))
        })
    }

    // Reuse the editor's typed saved-state keys. Persist no Android Parcel bytes.
    private fun write(bundle: Bundle): JSONObject = JSONObject().apply {
        for (key in bundle.keySet()) {
            @Suppress("DEPRECATION")
            when (val value = bundle.get(key)) {
                is List<*> -> put(key, JSONArray(value.map { write(it as Bundle) }))
                is Int, is Boolean, is String -> put(key, value)
                null -> Unit
                else -> error("Unbekanntes Entwurfsfeld: $key")
            }
        }
    }

    private fun read(json: JSONObject): Bundle = Bundle().apply {
        for (key in json.keys()) when (val value = json.get(key)) {
            is String -> putString(key, value)
            is Boolean -> putBoolean(key, value)
            is Int -> putInt(key, value)
            is JSONArray -> putParcelableArrayList(key, ArrayList(List(value.length()) { read(value.getJSONObject(it)) }))
            else -> error("Ungültiges Entwurfsfeld: $key")
        }
    }
}
