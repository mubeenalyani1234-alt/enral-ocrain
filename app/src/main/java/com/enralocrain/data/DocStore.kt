package com.enralocrain.data

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Doc(val id: String, val title: String, val text: String, val updatedAt: Long)

/** Plain-text documents kept in one private, atomically written JSON file. */
object DocStore {
    private const val FORMAT = "enral-ocrain-docs"

    private fun file(context: Context) = AtomicFile(File(context.filesDir, "docs.json"))

    @Synchronized
    fun all(context: Context): List<Doc> {
        val target = file(context)
        if (!target.baseFile.exists()) return emptyList()
        return parse(target.readFully().toString(Charsets.UTF_8))
    }

    @Synchronized
    fun save(context: Context, doc: Doc) = replaceAll(context, all(context).filter { it.id != doc.id } + doc)

    @Synchronized
    fun delete(context: Context, id: String) = replaceAll(context, all(context).filter { it.id != id })

    @Synchronized
    fun replaceAll(context: Context, docs: List<Doc>) {
        val target = file(context)
        val stream = target.startWrite()
        try {
            stream.write(toJson(docs).toByteArray(Charsets.UTF_8))
            target.finishWrite(stream)
        } catch (error: Exception) {
            target.failWrite(stream)
            throw error
        }
    }

    fun toJson(docs: List<Doc>): String {
        val items = JSONArray()
        docs.forEach {
            items.put(JSONObject().put("id", it.id).put("title", it.title).put("text", it.text).put("updatedAt", it.updatedAt))
        }
        return JSONObject().put("format", FORMAT).put("docs", items).toString()
    }

    fun parse(json: String): List<Doc> {
        val root = JSONObject(json)
        require(root.optString("format") == FORMAT) { "This is not an ENRAL OCRAIN docs backup." }
        val items = root.getJSONArray("docs")
        return (0 until items.length()).map {
            val item = items.getJSONObject(it)
            Doc(item.getString("id"), item.optString("title"), item.optString("text"), item.optLong("updatedAt"))
        }
    }
}
