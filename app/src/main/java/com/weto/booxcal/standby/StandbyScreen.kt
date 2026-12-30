package com.weto.booxcal.standby

import kotlinx.coroutines.flow.catch
import com.weto.booxcal.util.toMillis
import java.util.Locale
import java.time.temporal.IsoFields
import java.time.LocalTime
import java.time.LocalDateTime
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.hardware.display.DisplayManager
import android.os.Build
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import androidx.annotation.StringRes
import com.onyx.android.sdk.api.device.screensaver.ScreenResourceManager
import com.weto.booxcal.R
import com.weto.booxcal.data.local.dao.EventWithCalendar
import com.weto.booxcal.data.local.dao.TaskWithList
import com.weto.booxcal.data.settings.AppSettings
import com.weto.booxcal.di.Graph
import com.weto.booxcal.domain.planner.buildCompass
import com.weto.booxcal.domain.planner.link
import com.weto.booxcal.domain.planner.planner
import com.weto.booxcal.domain.usecase.buildDayBuckets
import com.weto.booxcal.util.AppLocale
import com.weto.booxcal.util.DateFormats
import com.weto.booxcal.util.MILLIS_PER_DAY
import com.weto.booxcal.util.resolveDateTime
import com.weto.booxcal.util.startOfWeek
import com.weto.booxcal.widget.AgendaWidgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val TAG = "StandbyScreen"

/**
 * La pantalla de reposo del Boox con la misión, la semana y el día.
 *
 * El sistema solo admite una imagen fija, así que se dibuja y se le entrega de
 * nuevo cada vez que cambia algo de lo que enseña: mientras se usa la app,
 * tras sincronizar y al cambiar de día. Con la tablet ya dormida no se repinta.
 */
@OptIn(ExperimentalCoroutinesApi::class)
object StandbyScreen {
    private const val FILE_NAME = "booxcal-reposo.png"
    private const val FOLDER = "Pictures/BooxCal"

    /** Se espera a que acabe la ráfaga de cambios de una edición o una bajada. */
    private const val SETTLE_MILLIS = 1_000L

    /** Solo sirve para saber el día y qué eventos ya acabaron. */
    private val clock = MutableStateFlow(LocalDateTime.now())
    private val mutex = Mutex()

    @Volatile
    var enabled = false
        private set

    fun start(context: Context) {
        Graph.applicationScope.launch {
            Graph.settings.settings.map { it.standbyEnabled }.distinctUntilChanged()
                .flatMapLatest { on ->
                    enabled = on
                    if (on) content() else flowOf(null)
                }
                .collectLatest { content ->
                    if (content == null) return@collectLatest
                    delay(SETTLE_MILLIS)
                    runCatching { publish(context, content, showHint = false) }
                        .onFailure { Log.w(TAG, "No se pudo actualizar la pantalla de reposo", it) }
                    AgendaWidgets.scheduleMidnight(context)
                }
        }
    }

    /** Por si ha cambiado el día o ha acabado algún evento. */
    fun checkClock() {
        clock.value = LocalDateTime.now()
    }

    /** Lo que pide el usuario a mano: el Boox enseña su propio aviso de si ha valido. */
    suspend fun applyNow(context: Context) {
        checkClock()
        publish(context, watch().first(), showHint = true)
    }

    /** Un fallo aquí deja la pantalla de reposo como estaba; nunca cierra la app. */
    fun content(): Flow<StandbyContent> =
        watch().catch { Log.w(TAG, "No se pudo preparar la pantalla de reposo", it) }

    private fun watch(): Flow<StandbyContent> =
        combine(Graph.settings.settings.map { it.relevant() }.distinctUntilChanged(), clock) { s, now -> s to now }
            .flatMapLatest { (settings, now) ->
                val day = now.toLocalDate()
                combine(
                    Graph.taskRepository.observeVisible(),
                    Graph.eventRepository.observeRange(day, day.plusDays(1), ZoneId.systemDefault()),
                ) { tasks, events -> build(settings, now, tasks, events) }
            }
            .distinctUntilChanged()

    /** Solo los ajustes que se ven: la hora de cada sincronización no debe repintar nada. */
    private fun AppSettings.relevant() = AppSettings(
        weekStart = weekStart, plannerRoles = plannerRoles, mission = mission, standbyShowDay = standbyShowDay,
    )

    private fun build(
        settings: AppSettings,
        now: LocalDateTime,
        tasks: List<TaskWithList>,
        events: List<EventWithCalendar>,
    ): StandbyContent {
        val zone = ZoneId.systemDefault()
        val day = now.toLocalDate()
        val locale = AppLocale.locale(Graph.appContext)
        fun format(date: LocalDate, pattern: String) = date.format(DateTimeFormatter.ofPattern(pattern, locale)).replace(".", "")
        fun capital(text: String) = text.replaceFirstChar { it.titlecase(locale) }
        val untitled = text(R.string.common_untitled)

        val week = buildCompass(tasks, settings.plannerRoles, day.startOfWeek(settings.weekStart), day)
        val done = week.rocks.count { it.done }
        val rocks = (week.rocks.sortedBy { it.done }.map { it.row } + week.waiting).map { row ->
            val isDone = row.task.completedAt != null
            val due = row.task.dueDayMillis?.let { format(LocalDate.ofEpochDay(Math.floorDiv(it, MILLIS_PER_DAY)), "EEE d") }
            StandbyContent.Rock(
                text = row.planner.text.ifBlank { untitled },
                detail = listOfNotNull(row.link.role, due).joinToString(" · "),
                done = isDone,
            )
        }

        return StandbyContent(
            today = day,
            weekday = capital(format(day, "EEEE")),
            month = capital(day.format(DateFormats.literal("LLLL yyyy", locale))),
            weekLabel = text(R.string.standby_week, day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)),
            weekStart = settings.weekStart,
            dayLetters = (0L..6L).map { format(day.startOfWeek(settings.weekStart).plusDays(it), "EEEEE").uppercase(locale) },
            mission = settings.mission.mission,
            values = settings.mission.valueList.joinToString("  ·  "),
            rocks = StandbyContent.Rocks(
                title = text(R.string.standby_rocks).uppercase(locale),
                lines = rocks,
                empty = text(R.string.strip_none),
                count = if (week.rocks.isEmpty()) "" else "$done/${week.rocks.size}",
            ),
            day = if (settings.standbyShowDay) buildDay(now, tasks, events, untitled, zone, locale) else null,
            // Sin dar formato: el número lo pone el dibujo.
            moreFormat = Graph.appContext.getString(R.string.standby_more),
        )
    }

    private fun buildDay(
        now: LocalDateTime,
        tasks: List<TaskWithList>,
        events: List<EventWithCalendar>,
        untitled: String,
        zone: ZoneId,
        locale: Locale,
    ): StandbyContent.Day {
        val day = now.toLocalDate()
        val bucket = buildDayBuckets(day, day.plusDays(1), events, tasks, emptySet(), zone).getValue(day)
        val (past, ahead) = bucket.timed.partition { it.event.endMillis <= now.toMillis(zone) }
        val (done, open) = bucket.tasks.partition { it.task.completedAt != null }
        val eventCount = bucket.banners.size + bucket.timed.size
        return StandbyContent.Day(
            agendaTitle = text(R.string.standby_agenda).uppercase(locale),
            agendaCount = if (eventCount == 0) "" else count(eventCount, R.string.widget_events_one, R.string.widget_events_many),
            allDay = bucket.banners.map { it.event.title.ifBlank { untitled } },
            earlier = if (past.isEmpty()) null else count(past.size, R.string.standby_earlier_one, R.string.standby_earlier_many),
            events = ahead.map {
                val time = resolveDateTime(it.event.startMillis, false, zone).toLocalTime().format(CLOCK)
                StandbyContent.Event(time, it.event.title.ifBlank { untitled })
            },
            agendaEmpty = text(if (past.isEmpty()) R.string.standby_free_day else R.string.standby_day_over),
            tasksTitle = text(R.string.standby_tasks).uppercase(locale),
            tasksCount = if (open.isEmpty()) "" else count(open.size, R.string.standby_open_one, R.string.standby_open_many),
            tasks = open.map { StandbyContent.Task(it.planner.tag.label, it.planner.text.ifBlank { untitled }) },
            tasksEmpty = text(if (done.isEmpty()) R.string.standby_no_tasks else R.string.standby_all_done),
            doneText = if (done.isEmpty()) null else count(done.size, R.string.standby_done_one, R.string.standby_done_many),
            done = done.size,
            total = bucket.tasks.size,
            progress = text(R.string.standby_progress, done.size, bucket.tasks.size),
        )
    }

    private fun count(n: Int, @StringRes one: Int, @StringRes many: Int) = text(if (n == 1) one else many, n)

    private suspend fun publish(context: Context, content: StandbyContent, showHint: Boolean) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val (width, height) = screenSize(context)
            val bitmap = render(content, width, height)
            val path = try { save(context, bitmap) } finally { bitmap.recycle() }
            if (!ScreenResourceManager.setScreensaver(context, path, showHint)) throw IOException(path)
        }
    }

    fun render(content: StandbyContent, width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        val stamp = text(R.string.standby_updated, LocalTime.now().format(CLOCK)) + " · BooxCal"
        drawStandby(content, stamp, BitmapCanvas(bitmap))
        return bitmap
    }

    /** El tamaño físico, siempre en vertical. */
    @Suppress("DEPRECATION")
    fun screenSize(context: Context): Pair<Int, Int> {
        val metrics = DisplayMetrics()
        context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(metrics)
        return minOf(metrics.widthPixels, metrics.heightPixels) to maxOf(metrics.widthPixels, metrics.heightPixels)
    }

    /**
     * En la carpeta de imágenes: la lee el sistema, que es otra app. El nombre
     * no cambia, así que también vale elegirla a mano en los ajustes del Boox.
     */
    private fun save(context: Context, bitmap: Bitmap): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val file = File(context.getExternalFilesDir(null), FILE_NAME)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return file.absolutePath
        }
        val resolver = context.contentResolver
        val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        fun write(id: Long) {
            val uri = android.content.ContentUris.withAppendedId(images, id)
            resolver.openOutputStream(uri, "wt")?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                ?: throw IOException("$uri")
        }
        fun path(id: Long): String? = resolver.query(
            android.content.ContentUris.withAppendedId(images, id), arrayOf(MediaStore.Images.Media.DATA), null, null, null,
        )?.use { if (it.moveToFirst()) it.getString(0) else null }

        val existing = resolver.query(
            images, arrayOf(MediaStore.Images.Media._ID),
            "${MediaStore.Images.Media.DISPLAY_NAME} = ? AND ${MediaStore.Images.Media.RELATIVE_PATH} = ?",
            arrayOf(FILE_NAME, "$FOLDER/"), null,
        )?.use { if (it.moveToFirst()) it.getLong(0) else null }
        // Puede ser de una instalación anterior o haberse borrado el archivo: entonces, una nueva.
        if (existing != null && runCatching { write(existing) }.isSuccess) path(existing)?.let { return it }

        val created = resolver.insert(
            images,
            ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, FILE_NAME)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, FOLDER)
            },
        ) ?: throw IOException(FOLDER)
        val id = android.content.ContentUris.parseId(created)
        write(id)
        return path(id) ?: throw IOException("$created")
    }

    private fun text(@StringRes id: Int, vararg args: Any): String = Graph.appContext.getString(id, *args)

    private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
}

private class BitmapCanvas(bitmap: Bitmap) : StandbyCanvas {
    private val canvas = Canvas(bitmap)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    override val width = bitmap.width.toFloat()
    override val height = bitmap.height.toFloat()

    private fun font(size: Float, font: StandbyFont) {
        paint.style = Paint.Style.FILL
        paint.textSize = size
        paint.typeface = when (font) {
            StandbyFont.LIGHT -> LIGHT_FACE
            StandbyFont.NORMAL -> Typeface.DEFAULT
            StandbyFont.BOLD -> Typeface.DEFAULT_BOLD
        }
    }

    override fun measure(text: String, size: Float, font: StandbyFont): Float {
        font(size, font)
        return paint.measureText(text)
    }

    override fun text(text: String, x: Float, baseline: Float, size: Float, font: StandbyFont, gray: Int) {
        font(size, font)
        paint.color = Color.rgb(gray, gray, gray)
        canvas.drawText(text, x, baseline, paint)
    }

    override fun box(x: Float, y: Float, width: Float, height: Float, radius: Float, gray: Int, stroke: Float?) {
        paint.color = Color.rgb(gray, gray, gray)
        paint.style = if (stroke == null) Paint.Style.FILL else Paint.Style.STROKE
        paint.strokeWidth = stroke?.coerceAtLeast(1f) ?: 0f
        canvas.drawRoundRect(x, y, x + width, y + height, radius, radius, paint)
    }

    private companion object {
        val LIGHT_FACE: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    }
}
