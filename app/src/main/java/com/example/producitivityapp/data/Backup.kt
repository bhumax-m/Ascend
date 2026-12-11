package com.example.producitivityapp.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A full save of the app in one JSON file: every settings file (player, quests, habits, shop,
 * schedule, timers, app passes, preferences) plus small files such as the profile photo.
 * Restoring replaces everything, then restarts the app so it loads the restored save.
 */
object Backup {
    private const val APP = "ascend"
    private const val VERSION = 1
    private const val MAX_FILE = 3_000_000L

    private fun prefNames(ctx: Context): List<String> =
        File(ctx.applicationInfo.dataDir, "shared_prefs").listFiles()
            ?.filter { it.name.endsWith(".xml") }
            ?.map { it.name.removeSuffix(".xml") }
            ?.filter { !it.startsWith("androidx") && !it.startsWith("WebView") }
            .orEmpty()

    fun export(ctx: Context): String {
        val prefs = JSONObject()
        prefNames(ctx).forEach { name ->
            val obj = JSONObject()
            ctx.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (k, v) ->
                val e = when (v) {
                    is String -> JSONObject().put("t", "s").put("v", v)
                    is Int -> JSONObject().put("t", "i").put("v", v)
                    is Long -> JSONObject().put("t", "l").put("v", v)
                    is Float -> JSONObject().put("t", "f").put("v", v.toDouble())
                    is Boolean -> JSONObject().put("t", "b").put("v", v)
                    is Set<*> -> JSONObject().put("t", "set").put("v", JSONArray(v.map { it.toString() }))
                    else -> null
                }
                if (e != null) obj.put(k, e)
            }
            prefs.put(name, obj)
        }
        val files = JSONObject()
        ctx.filesDir.listFiles()?.filter { it.isFile && it.length() in 1..MAX_FILE }?.forEach {
            files.put(it.name, Base64.encodeToString(it.readBytes(), Base64.NO_WRAP))
        }
        return JSONObject()
            .put("app", APP).put("version", VERSION).put("created", System.currentTimeMillis())
            .put("prefs", prefs).put("files", files)
            .toString()
    }

    /** Restores [json]. Returns null on success, or a message saying what was wrong. */
    fun restore(ctx: Context, json: String): String? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return "That file isn't a save file."
        if (root.optString("app") != APP) return "That file isn't an Ascend save."
        val prefs = root.optJSONObject("prefs") ?: return "The save file is empty."
        return runCatching {
            prefs.keys().forEach { name ->
                val obj = prefs.getJSONObject(name)
                val ed = ctx.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
                obj.keys().forEach { k ->
                    val e = obj.getJSONObject(k)
                    when (e.getString("t")) {
                        "s" -> ed.putString(k, e.getString("v"))
                        "i" -> ed.putInt(k, e.getInt("v"))
                        "l" -> ed.putLong(k, e.getLong("v"))
                        "f" -> ed.putFloat(k, e.getDouble("v").toFloat())
                        "b" -> ed.putBoolean(k, e.getBoolean("v"))
                        "set" -> { val a = e.getJSONArray("v"); ed.putStringSet(k, (0 until a.length()).map { a.getString(it) }.toSet()) }
                    }
                }
                ed.commit()
            }
            root.optJSONObject("files")?.let { f ->
                f.keys().forEach { n ->
                    if ('/' !in n && '\\' !in n && ".." !in n) File(ctx.filesDir, n).writeBytes(Base64.decode(f.getString(n), Base64.DEFAULT))
                }
            }
            // Whatever was being tested is over.
            safeFile(ctx).delete()
            refresh(ctx)
            null
        }.getOrElse { "Couldn't restore: ${it.message}" }
    }

    // ---------------------------------------------------------------- test sessions
    // The developer panel and Settings share this one system. The first test change keeps a full copy
    // of the real save aside and holds the automatic copy, so test data never replaces it.

    private fun safeFile(ctx: Context) = File(File(ctx.filesDir, "safe"), "real-save.json")

    /** When the test session began (0 = none). */
    val testSince = kotlinx.coroutines.flow.MutableStateFlow(0L)

    fun refresh(ctx: Context) { testSince.value = safeFile(ctx).let { if (it.exists()) it.lastModified().coerceAtLeast(1) else 0L } }
    fun testing(ctx: Context) = safeFile(ctx).exists()

    /** Keeps the real save aside (and copies it to Downloads) before anything is changed for a test. */
    fun beginTest(ctx: Context) {
        if (testing(ctx)) return
        val json = export(ctx)
        val f = safeFile(ctx)
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, "real-save.tmp")
        tmp.writeText(json)
        tmp.renameTo(f)
        refresh(ctx)
        if (autoEnabled(ctx)) Thread { runCatching { saveToDownloads(ctx, json) } }.start()
    }

    /** Ends the test. [keep] = carry on with the test changes; otherwise the real save comes back (restart the app after). */
    fun endTest(ctx: Context, keep: Boolean): String? {
        val f = safeFile(ctx)
        if (!f.exists()) return "No test is running."
        if (!keep) return restore(ctx, f.readText())
        f.delete()
        refresh(ctx)
        return null
    }

    /** Restarts the app so every part reloads from the restored save. */
    fun restart(ctx: Context) {
        val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName) ?: return
        ctx.startActivity(Intent.makeRestartActivityTask(launch.component))
        Runtime.getRuntime().exit(0)
    }

    fun fileName(today: Long) = "ascend-save-${java.time.LocalDate.ofEpochDay(today)}.json"

    // ---------------------------------------------------------------- automatic copy
    // Android 10+: one file in the phone's Downloads/Ascend folder, refreshed whenever the app goes
    // to the background. Downloads belongs to the user, so the copy survives uninstalling the app.

    const val FOLDER = "Download/Ascend"
    const val AUTO_FILE = "ascend-backup.json"
    private const val MIN_GAP_MS = 10 * 60_000L
    private const val K_AT = "backupAt"
    private const val K_AUTO = "backupAuto"

    private fun settings(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    val autoSupported get() = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q
    fun autoEnabled(ctx: Context) = settings(ctx).getBoolean(K_AUTO, true)
    fun setAutoEnabled(ctx: Context, on: Boolean) = settings(ctx).edit().putBoolean(K_AUTO, on).apply()
    fun lastAt(ctx: Context) = settings(ctx).getLong(K_AT, 0)

    /** Writes the automatic copy if it is on and the last one is over 10 minutes old. Never throws. */
    fun autoSave(ctx: Context) {
        if (!autoSupported || !autoEnabled(ctx) || testing(ctx) || System.currentTimeMillis() - lastAt(ctx) < MIN_GAP_MS) return
        saveToDownloads(ctx)
    }

    /** Writes the copy to Downloads/Ascend now (the real save, if a test is running). Returns null on success, or what went wrong. */
    fun saveToDownloads(ctx: Context, json: String = safeFile(ctx).takeIf { it.exists() }?.readText() ?: export(ctx)): String? {
        if (!autoSupported) return "Needs Android 10 or newer."
        return runCatching {
            val r = ctx.contentResolver
            val coll = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            // Android only lists the files this install created, so after a reinstall a new file is made.
            val existing = r.query(
                coll, arrayOf(MediaColumns._ID),
                "${MediaColumns.RELATIVE_PATH}=? AND ${MediaColumns.DISPLAY_NAME}=?", arrayOf("$FOLDER/", AUTO_FILE), null,
            )?.use { c -> if (c.moveToFirst()) ContentUris.withAppendedId(coll, c.getLong(0)) else null }
            val uri = existing ?: r.insert(coll, ContentValues().apply {
                put(MediaColumns.DISPLAY_NAME, AUTO_FILE)
                put(MediaColumns.MIME_TYPE, "application/json")
                put(MediaColumns.RELATIVE_PATH, "$FOLDER/")
            }) ?: return "Couldn't create the file in Downloads."
            r.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) }
            settings(ctx).edit().putLong(K_AT, System.currentTimeMillis()).apply()
            null
        }.getOrElse { "Couldn't back up: ${it.message}" }
    }

    /** File picker for restoring, opening in Downloads/Ascend. */
    class Picker : androidx.activity.result.contract.ActivityResultContracts.OpenDocument() {
        override fun createIntent(context: Context, input: Array<String>): Intent =
            super.createIntent(context, input).putExtra(
                android.provider.DocumentsContract.EXTRA_INITIAL_URI,
                android.net.Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload%2FAscend"),
            )
    }
}
