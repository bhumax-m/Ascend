package com.example.producitivityapp.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.example.producitivityapp.MainActivity
import com.example.producitivityapp.R
import com.example.producitivityapp.data.GameLogic
import com.example.producitivityapp.data.GameState
import com.example.producitivityapp.data.Storage
import com.example.producitivityapp.prefs.UserPrefs
import com.example.producitivityapp.schedule.ScheduleLogic
import com.example.producitivityapp.schedule.ScheduleRepo
import java.time.LocalDate

/** Home-screen widgets. Today can be tapped to finish things; the others open the matching part of the app. */
object Widgets {
    private val providers = listOf(StatusWidget::class.java, TodayWidget::class.java, NextEventWidget::class.java)

    /** Redraws every placed widget. Cheap when none are placed. */
    fun refresh(context: Context, known: GameState? = null) {
        val ctx = context.applicationContext
        val mgr = AppWidgetManager.getInstance(ctx) ?: return
        val placed = providers.associateWith { mgr.getAppWidgetIds(ComponentName(ctx, it)) }
        if (placed.values.all { it.isEmpty() }) return
        val today = LocalDate.now().toEpochDay()
        val state = runCatching {
            GameLogic.rollover(known ?: Storage(ctx).load(), today).state
        }.getOrDefault(GameState())
        placed[StatusWidget::class.java]?.forEach { mgr.updateAppWidget(it, status(ctx, state)) }
        placed[TodayWidget::class.java]?.takeIf { it.isNotEmpty() }?.let { ids ->
            ids.forEach { mgr.updateAppWidget(it, today(ctx, state, today)) }
            @Suppress("DEPRECATION") mgr.notifyAppWidgetViewDataChanged(ids, R.id.w_list)
        }
        placed[NextEventWidget::class.java]?.forEach { mgr.updateAppWidget(it, next(ctx)) }
    }

    private fun open(ctx: Context, tab: String, code: Int) = PendingIntent.getActivity(
        ctx, code,
        // Straight to the thing that was tapped: no quote first.
        Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, tab).putExtra(MainActivity.EXTRA_QUIET, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun status(ctx: Context, s: GameState) = RemoteViews(ctx.packageName, R.layout.widget_status).apply {
        val p = s.player
        if (p == null) {
            setTextViewText(R.id.w_name, "Awaken in Ascend")
            setTextViewText(R.id.w_level, "LV.—")
            setTextViewText(R.id.w_rank, "")
            setTextViewText(R.id.w_gold, "")
            setTextViewText(R.id.w_sub, "Tap to begin")
            setProgressBar(R.id.w_xp, 100, 0, false)
        } else {
            setTextViewText(R.id.w_name, "${p.name} · ${p.rank.title}")
            setTextViewText(R.id.w_level, "LV.${p.level}")
            setTextViewText(R.id.w_rank, "${p.rank.name}-RANK")
            setTextViewText(R.id.w_gold, "${p.gold} G")
            setProgressBar(R.id.w_xp, p.xpToNext, p.xp, false)
            val left = s.quests.count { !it.done }
            setTextViewText(R.id.w_sub, "🔥 ${p.streak}d streak · $left quest${if (left == 1) "" else "s"} left")
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, "status", 5001))
    }

    /**
     * Today, tappable: every circle finishes its dungeon or habit (or takes it back) right on the
     * home screen. The header opens the app; ✎ writes a note; ▶ opens Focus; ＋ opens the add box.
     */
    private fun today(ctx: Context, s: GameState, today: Long) = RemoteViews(ctx.packageName, R.layout.widget_today).apply {
        val items = com.example.producitivityapp.data.Today.items(s, today, weekStart())
        val left = items.count { !it.done }
        setTextViewText(R.id.w_count, when {
            s.player == null -> "Open Ascend to begin"
            items.isEmpty() -> "Nothing planned"
            left == 0 -> "All ${items.size} done ✓"
            else -> "${items.size - left} of ${items.size} done"
        })
        setRemoteAdapter(R.id.w_list, Intent(ctx, TodayListService::class.java))
        setEmptyView(R.id.w_list, R.id.w_empty)
        setPendingIntentTemplate(R.id.w_list, PendingIntent.getBroadcast(
            ctx, 5010, Intent(ctx, WidgetTapReceiver::class.java),
            // Each row fills in which item it is, so this one has to be changeable. It names our own receiver.
            PendingIntent.FLAG_UPDATE_CURRENT or if (android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0,
        ))
        setOnClickPendingIntent(R.id.w_head, open(ctx, "today", 5002))
        setOnClickPendingIntent(R.id.w_focus, open(ctx, "timers", 5004))
        setOnClickPendingIntent(R.id.w_add, open(ctx, "add", 5005))
        setOnClickPendingIntent(R.id.w_empty, open(ctx, "today", 5006))
        setOnClickPendingIntent(R.id.w_note, PendingIntent.getActivity(
            ctx, 5007, com.example.producitivityapp.QuickNoteActivity.intent(ctx), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        ))
    }

    internal fun weekStart() = runCatching { UserPrefs.weekStart.value }.getOrDefault(1)

    /** One row of the Today widget. */
    internal fun todayRow(ctx: Context, item: com.example.producitivityapp.data.TodayItem, today: Long) =
        RemoteViews(ctx.packageName, R.layout.widget_today_row).apply {
            val c = item.argb.toInt()
            setTextViewText(R.id.r_circle, if (item.done) "●" else "○")
            setTextColor(R.id.r_circle, if (item.done) 0xFF52F0B4.toInt() else c)
            setContentDescription(R.id.r_circle, (if (item.done) "Undo " else "Finish ") + item.title)
            setTextViewText(R.id.r_title, (if (item.kind == com.example.producitivityapp.data.TodayKind.STUDY) "📖 " else "") + item.title)
            setTextColor(R.id.r_title, if (item.done) 0xFF5C6F8C.toInt() else 0xFFE4F1FF.toInt())
            setInt(R.id.r_title, "setPaintFlags", if (item.done) android.graphics.Paint.STRIKE_THRU_TEXT_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG else android.graphics.Paint.ANTI_ALIAS_FLAG)
            setTextViewText(R.id.r_tag, item.tag)
            setTextColor(R.id.r_tag, if (item.done) 0xFF5C6F8C.toInt() else c)
            setOnClickFillInIntent(R.id.r_circle, Intent().putExtra("op", item.op).putExtra("day", today).putExtra("title", item.title))
        }
    private fun next(ctx: Context) = RemoteViews(ctx.packageName, R.layout.widget_next).apply {
        ScheduleRepo.init(ctx)
        val now = System.currentTimeMillis()
        val o = ScheduleLogic.next(ScheduleRepo.all.value, now)
        if (o == null) {
            setTextViewText(R.id.w_title, "Nothing scheduled")
            setTextViewText(R.id.w_time, "Add your timetable in Ascend")
            setViewVisibility(R.id.w_count, View.GONE)
            setViewVisibility(R.id.w_far, View.GONE)
            setInt(R.id.w_bar, "setBackgroundColor", 0xFF3FA9FF.toInt())
        } else {
            val e = o.event
            val kind = ScheduleRepo.kindOf(e)
            val start = o.startMillis()
            val day = if (o.day == LocalDate.now().toEpochDay()) "Today" else
                LocalDate.ofEpochDay(o.day).format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM"))
            setTextViewText(R.id.w_title, e.title)
            setTextViewText(R.id.w_time, "$day · ${ScheduleRepo.timeText(e.startMin)}–${ScheduleRepo.timeText(e.endMin % (24 * 60))}" +
                if (e.location.isNotBlank()) " · ${e.location}" else "")
            setTextColor(R.id.w_kind, kind.argb.toInt())
            setTextViewText(R.id.w_kind, kind.label.uppercase())
            setInt(R.id.w_bar, "setBackgroundColor", kind.argb.toInt())
            val until = start - now
            if (until <= 0) {
                setViewVisibility(R.id.w_count, View.GONE)
                setViewVisibility(R.id.w_far, View.VISIBLE)
                setTextViewText(R.id.w_far, "NOW")
            } else if (until < 24 * 3_600_000L) {
                // Live countdown, ticking on the home screen without app updates.
                setViewVisibility(R.id.w_far, View.GONE)
                setViewVisibility(R.id.w_count, View.VISIBLE)
                setChronometer(R.id.w_count, SystemClock.elapsedRealtime() + until, "in %s", true)
                setChronometerCountDown(R.id.w_count, true)
            } else {
                setViewVisibility(R.id.w_count, View.GONE)
                setViewVisibility(R.id.w_far, View.VISIBLE)
                setTextViewText(R.id.w_far, "in ${until / 86_400_000L}d ${(until % 86_400_000L) / 3_600_000L}h")
            }
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, "schedule", 5003))
    }
}

class StatusWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Widgets.refresh(context)
}

class TodayWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Widgets.refresh(context)
}

class NextEventWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Widgets.refresh(context)
}

/** Supplies the Today widget's rows. */
class TodayListService : android.widget.RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = Rows(applicationContext)

    private class Rows(private val ctx: Context) : RemoteViewsFactory {
        private var items: List<com.example.producitivityapp.data.TodayItem> = emptyList()
        private var day = 0L
        override fun onCreate() {}
        override fun onDestroy() {}
        override fun onDataSetChanged() {
            day = LocalDate.now().toEpochDay()
            items = runCatching {
                com.example.producitivityapp.data.Today.items(GameLogic.rollover(Storage(ctx).load(), day).state, day, Widgets.weekStart())
            }.getOrDefault(emptyList())
        }
        override fun getCount() = items.size
        override fun getViewAt(position: Int): RemoteViews =
            items.getOrNull(position)?.let { Widgets.todayRow(ctx, it, day) } ?: RemoteViews(ctx.packageName, R.layout.widget_today_row)
        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 1
        override fun getItemId(position: Int) = items.getOrNull(position)?.let { (it.id shl 1) or (if (it.isHabit) 1 else 0) } ?: position.toLong()
        override fun hasStableIds() = true
    }
}

/** A tap on a circle in the Today widget. */
class WidgetTapReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val op = intent.getStringExtra("op") ?: return
        val today = LocalDate.now().toEpochDay()
        // Drawn before midnight, tapped after: redraw for the new day instead of finishing the wrong one.
        if (intent.getLongExtra("day", 0) != today) { Widgets.refresh(context); return }
        if (op.take(2) !in setOf("Q+", "Q-", "H+", "H-")) return
        val changed = com.example.producitivityapp.data.QuickActions.perform(context, op, today)
        if (changed == null) { Widgets.refresh(context); return }
        com.example.producitivityapp.fx.Haptics.tick()
        val title = intent.getStringExtra("title").orEmpty()
        android.widget.Toast.makeText(context, if (op[1] == '+') "✓ $title" else "Taken back: $title", android.widget.Toast.LENGTH_SHORT).show()
    }
}