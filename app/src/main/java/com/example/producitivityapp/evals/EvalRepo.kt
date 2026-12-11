package com.example.producitivityapp.evals

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Stores the evaluation book (components, topics, marks, plan state) in its own settings file. */
object EvalRepo {
    private var prefs: android.content.SharedPreferences? = null
    private val _book = MutableStateFlow(EvalBook())
    val book: StateFlow<EvalBook> = _book

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences("evals", Context.MODE_PRIVATE)
        _book.value = prefs?.getString("book", null)?.let { runCatching { decode(it) }.getOrNull() } ?: EvalBook()
    }

    fun update(change: (EvalBook) -> EvalBook) {
        val b = change(_book.value)
        _book.value = b
        prefs?.edit()?.putString("book", encode(b))?.apply()
    }

    // ---------------------------------------------------------------- JSON

    fun encode(b: EvalBook): String = JSONObject()
        .put("next", b.nextId).put("daily", b.dailyMinutes).put("offDay", b.offeredDay)
        .put("offered", JSONArray(b.offered.toList()))
        .put("dungeons", JSONObject().also { o -> b.dungeons.forEach { (q, k) -> o.put(q.toString(), k) } })
        .put("evals", JSONArray(b.evals.map { e ->
            JSONObject().put("id", e.id).put("course", e.courseId).put("name", e.name).put("kind", e.kind.name).put("max", e.max.toDouble())
                .put("day", e.day ?: -1).put("score", e.score?.toDouble() ?: JSONObject.NULL).put("missed", e.missed).put("group", e.group)
                .put("topics", JSONArray(e.topicIds)).put("prep", e.prep).put("revised", JSONArray(e.revised.toList()))
        }))
        .put("topics", JSONArray(b.topics.map { t ->
            JSONObject().put("id", t.id).put("course", t.courseId).put("name", t.name).put("diff", t.difficulty).put("conf", t.confidence).put("done", t.done)
        }))
        .put("groups", JSONArray(b.groups.map { JSONObject().put("course", it.courseId).put("group", it.group).put("keep", it.keep) }))
        .put("courses", JSONArray(b.courses.map { c ->
            JSONObject().put("course", c.courseId).put("target", c.target)
                .put("cutoffs", JSONObject().also { o -> c.cutoffs.forEach { (g, v) -> o.put(g, v.toDouble()) } })
        }))
        .toString()

    fun decode(s: String): EvalBook {
        val o = JSONObject(s)
        fun JSONArray?.objs() = if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }
        fun JSONArray?.longs() = if (this == null) emptyList() else (0 until length()).map { getLong(it) }
        return EvalBook(
            nextId = o.optLong("next", 1), dailyMinutes = o.optInt("daily", 120), offeredDay = o.optLong("offDay"),
            offered = o.optJSONArray("offered")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet(),
            dungeons = o.optJSONObject("dungeons")?.let { d -> d.keys().asSequence().associate { it.toLong() to d.getString(it) } } ?: emptyMap(),
            evals = o.optJSONArray("evals").objs().mapNotNull { e ->
                runCatching {
                    Evaluative(
                        e.getLong("id"), e.getLong("course"), e.getString("name"),
                        runCatching { EvalKind.valueOf(e.getString("kind")) }.getOrDefault(EvalKind.OTHER), e.getDouble("max").toFloat(),
                        day = e.optLong("day", -1).takeIf { it >= 0 },
                        score = if (e.isNull("score")) null else e.getDouble("score").toFloat(),
                        missed = e.optBoolean("missed"), group = e.optString("group"),
                        topicIds = e.optJSONArray("topics").longs(), prep = e.optInt("prep"), revised = e.optJSONArray("revised").longs().toSet(),
                    )
                }.getOrNull()
            },
            topics = o.optJSONArray("topics").objs().mapNotNull { t ->
                runCatching { Topic(t.getLong("id"), t.getLong("course"), t.getString("name"), t.optInt("diff", 2), t.optInt("conf"), t.optInt("done")) }.getOrNull()
            },
            groups = o.optJSONArray("groups").objs().map { BestOf(it.getLong("course"), it.getString("group"), it.optInt("keep", 1)) },
            courses = o.optJSONArray("courses").objs().map { c ->
                CourseMarks(c.getLong("course"), c.optInt("target", 80),
                    c.optJSONObject("cutoffs")?.let { co -> co.keys().asSequence().associateWith { co.getDouble(it).toFloat() } } ?: emptyMap())
            },
        )
    }
}
