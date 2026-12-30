package com.weto.booxcal.standby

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

    private val today = MutableStateFlow(LocalDate.now())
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

    /** Por si ha cambiado el día. */
    fun checkDay() {
        today.value = LocalDate.now()
    }

    /** Lo que pide el usuario a mano: el Boox enseña su propio aviso de si ha valido. */
    suspend fun applyNow(context: Context) {
        checkDay()
        publish(context, content().first(), showHint = true)
    }

    fun content(): Flow<StandbyContent> =
        combine(Graph.settings.settings.map { it.relevant() }.distinctUntilChanged(), today) { s, day -> s to day }
            .flatMapLatest { (settings, day) ->
                combine(
                    Graph.taskRepository.observeVisible(),
                    Graph.eventRepository.observeRange(day, day.plusDays(1), ZoneId.systemDefault()),
                ) { tasks, events -> build(settings, day, tasks, events) }
            }
            .distinctUntilChanged()

    /** Solo los ajustes que se ven: la hora de cada sincronización no debe repintar nada. */
    private fun AppSettings.relevant() = AppSettings(
        weekStart = weekStart, plannerRoles = plannerRoles, mission = mission, standbyShowDay = standbyShowDay,
    )

    private fun build(
        settings: AppSettings,
        day: LocalDate,
        tasks: List<TaskWithList>,
        events: List<EventWithCalendar>,
    ): StandbyContent {
        val zone = ZoneId.systemDefault()
        val locale = AppLocale.locale(Graph.appContext)
        fun format(date: LocalDate, pattern: String) = date.format(DateTimeFormatter.ofPattern(pattern, locale)).replace(".", "")
        fun capital(text: String) = text.replaceFirstChar { it.titlecase(locale) }
        val untitled = text(R.string.common_untitled)

        val week = buildCompass(tasks, settings.plannerRoles, day.startOfWeek(settings.weekStart), day)
        val done = week.rocks.count { it.done }
        val rocks = (week.rocks.sortedBy { it.done }.map { it.row } + week.waiting).map { row ->
            val isDone = row.task.completedAt != null
            val due = row.task.dueDayMillis?.let { format(LocalDate.ofEpochDay(Math.floorDiv(it, MILLIS_PER_DAY)), "EEE d") }
            StandbyContent.Line(
                lead = if (isDone) "✓" else "◆",
                text = row.planner.text.ifBlank { untitled },
                detail = listOfNotNull(row.link.role, due).joinToString(" · "),
                done = isDone,
            )
        }
        val bucket = buildDayBuckets(day, day.plusDays(1), events, tasks, emptySet(), zone).getValue(day)
        val dayLines = bucket.banners.map { StandbyContent.Line("•", it.event.title.ifBlank { untitled }, text(R.string.common_all_day)) } +
            bucket.timed.map {
                val time = resolveDateTime(it.event.startMillis, false, zone).toLocalTime().format(CLOCK)
                StandbyContent.Line(time, it.event.title.ifBlank { untitled })
            } +
            bucket.tasks.filter { it.task.completedAt == null }.map {
                StandbyContent.Line(it.planner.tag.label.ifEmpty { "–" }, it.planner.text.ifBlank { untitled })
            }

        return StandbyContent(
            today = day,
            weekday = capital(format(day, "EEEE")),
            month = capital(day.format(DateFormats.literal("LLLL yyyy", locale))),
            weekStart = settings.weekStart,
            dayLetters = (0L..6L).map { format(day.startOfWeek(settings.weekStart).plusDays(it), "EEEEE").uppercase(locale) },
            mission = settings.mission.mission,
            values = settings.mission.valueList.joinToString("  ·  "),
            rocks = StandbyContent.Section(
                title = text(R.string.standby_rocks).uppercase(locale),
                lines = rocks,
                empty = text(R.string.strip_none),
                count = if (week.rocks.isEmpty()) "" else "$done/${week.rocks.size}",
            ),
            day = if (!settings.standbyShowDay) null else StandbyContent.Section(
                title = text(R.string.common_today).uppercase(locale),
                lines = dayLines,
                empty = text(R.string.standby_free_day),
            ),
            moreFormat = text(R.string.standby_more),
        )
    }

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
        drawStandby(content, BitmapCanvas(bitmap))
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

    private fun text(@StringRes id: Int): String = Graph.appContext.getString(id)

    private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
}

private class BitmapCanvas(bitmap: Bitmap) : StandbyCanvas {
    private val canvas = Canvas(bitmap)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    override val width = bitmap.width.toFloat()
    override val height = bitmap.height.toFloat()

    private fun font(size: Float, bold: Boolean) {
        paint.textSize = size
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    override fun measure(text: String, size: Float, bold: Boolean): Float {
        font(size, bold)
        return paint.measureText(text)
    }

    override fun text(text: String, x: Float, baseline: Float, size: Float, bold: Boolean, gray: Int) {
        font(size, bold)
        paint.color = Color.rgb(gray, gray, gray)
        canvas.drawText(text, x, baseline, paint)
    }

    override fun line(x1: Float, x2: Float, y: Float, thickness: Float, gray: Int) {
        paint.color = Color.rgb(gray, gray, gray)
        canvas.drawRect(x1, y, x2, y + thickness.coerceAtLeast(1f), paint)
    }

    override fun box(x: Float, y: Float, width: Float, height: Float) {
        paint.color = Color.BLACK
        canvas.drawRoundRect(x, y, x + width, y + height, height / 5, height / 5, paint)
    }
}
