package com.fadetechs.conviene.service

import android.content.Context
import android.graphics.PixelFormat
import android.view.*
import android.widget.*
import android.content.Intent
import com.fadetechs.conviene.MainActivity
import com.fadetechs.conviene.core.*
import com.fadetechs.conviene.data.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** Native views keep the foreground overlay independent of an Activity/Compose lifecycle. */
@Singleton class OverlayController @Inject constructor(@ApplicationContext private val context: Context, private val prefs: Preferences, private val radar: Radar, private val ledger: LedgerRepository) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val views = mutableListOf<android.view.View>()
    private data class Badge(var value: Evaluation, var card: ScreenBounds, val box: LinearLayout, val params: WindowManager.LayoutParams, var moved: Boolean = false)
    private val badges = mutableMapOf<String, Badge>()
    private data class Guard(val value: Evaluation, val params: WindowManager.LayoutParams, var minimal: Boolean = false)
    private val guards = mutableMapOf<View, Guard>()
    private var detail: Evaluation? = null
    private var dragging = false
    private var stableMillis = 12_000L
    val captureReady get() = !dragging && android.os.SystemClock.elapsedRealtime() >= radar.overlayStableUntil
    private fun holdStill() {
        if(views.any { it.visibility == View.VISIBLE }) radar.overlayStableUntil = if(dragging) Long.MAX_VALUE else android.os.SystemClock.elapsedRealtime() + stableMillis
    }
    private var captureHidden = false
    private val captureVisibility = Mutex()
    /** Read the underlying offer, including the pixels covered by our own large panel. */
    suspend fun <T> withoutOverlay(capture: suspend () -> T): T? = captureVisibility.withLock {
        if(!captureReady) return@withLock null
        captureHidden = true
        views.forEach { it.visibility = View.INVISIBLE }
        try {
            delay(100) // Allow SurfaceFlinger to commit the hidden windows before capturing.
            capture()
        } finally {
            captureHidden = false
            views.forEach { it.visibility = View.VISIBLE; protect(it) }
            holdStill()
        }
    }
    fun hide() {
        views.toList().forEach { runCatching { wm.removeView(it) } }; views.clear(); badges.clear(); guards.clear(); detail = null
        dragging = false; radar.overlayStableUntil = 0L; radar.overlayBounds.value = emptyList()
    }
    private fun dismiss(id: String) {
        radar.dismiss(id)
        if(detail?.offer?.id == id) hide()
        else {
            badges.remove(id)?.box?.let { box ->
                runCatching { wm.removeView(box) }; views.remove(box); guards.remove(box)
            }
            updateBounds()
            if(views.isEmpty()) radar.overlayStableUntil = 0L
        }
    }
    private fun updateBounds() {
        radar.overlayBounds.value = views.filter { it.isAttachedToWindow && it.visibility == View.VISIBLE && it.width > 0 && it.height > 0 }.map { current ->
            val position = IntArray(2); current.getLocationOnScreen(position)
            ScreenBounds(position[0], position[1], position[0] + current.width, position[1] + current.height)
        }
    }
    private fun guarded(value: Evaluation) = !value.offer.simulated
    private fun usableScreen(): ScreenBounds {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val window = wm.currentWindowMetrics
            val inset = window.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            return ScreenBounds(window.bounds.left + inset.left, window.bounds.top + inset.top,
                window.bounds.right - inset.right, window.bounds.bottom - inset.bottom)
        }
        val metrics = realScreenMetrics(context)
        fun bar(name: String): Int {
            val id = context.resources.getIdentifier(name, "dimen", "android")
            return if (id == 0) 0 else context.resources.getDimensionPixelSize(id)
        }
        return ScreenBounds(0, bar("status_bar_height"), metrics.widthPixels, metrics.heightPixels - bar("navigation_bar_height"))
    }
    /** Prefer a position outside reject controls. Uncertain geometry keeps a visible, touch-through card. */
    private fun protect(view: View): Boolean {
        val guard = guards[view] ?: return true
        val safety = radar.overlaySafety.value
        val controls = safety?.takeIf { it.revision == radar.screenRevision }?.controls.orEmpty()
        val reliable = controls.isNotEmpty() && safety != null &&
            android.os.SystemClock.elapsedRealtime() - safety.observedAt in 0..2_000
        val params = guard.params
        val oldWidth = params.width
        val oldHeight = params.height
        val margin = (24 * context.resources.displayMetrics.density).toInt()
        fun placement(protected: List<ScreenBounds> = controls): ScreenBounds? {
            val screen = usableScreen()
            params.width = minOf(params.width, screen.width)
            view.measure(View.MeasureSpec.makeMeasureSpec(params.width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            val height = minOf(view.measuredHeight, screen.height)
            params.height = if (view.measuredHeight > screen.height) screen.height else WindowManager.LayoutParams.WRAP_CONTENT
            return safeOverlayBounds(screen, params.width, height,
                ScreenBounds(params.x, params.y, params.x + params.width, params.y + height),
                protected, margin)
        }
        var bounds = placement()
        var minimized = false
        if (bounds == null && !guard.minimal && view is LinearLayout) {
            guard.minimal = true
            minimized = true
            params.width = minOf(params.width, (180 * context.resources.displayMetrics.density).toInt())
            view.removeAllViews()
            view.addView(TextView(context).apply {
                text = guard.value.level.label(); textSize = 20f; setTextColor(foreground(guard.value.level))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                contentDescription = "${guard.value.level.label()}; toca para abrir el detalle"
            })
            view.setOnClickListener { scope.launch { showDetail(guard.value) } }
            bounds = placement()
        }
        val touchThrough = !reliable || bounds == null
        // If even the minimum card cannot avoid a reported target, never intercept touches there.
        // Android 12+ also requires low combined window opacity for touches through untrusted overlays.
        bounds = bounds ?: placement(emptyList()) ?: return false
        val oldFlags = params.flags
        val oldAlpha = params.alpha
        params.flags = if (touchThrough) params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            else params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        val opacityLimit = if (android.os.Build.VERSION.SDK_INT >= 31)
            context.getSystemService(android.hardware.input.InputManager::class.java).maximumObscuringOpacityForTouch else 0.8f
        // Sum <= limit also bounds combined opacity when several offer cards overlap.
        params.alpha = if (touchThrough) minOf(0.7f, opacityLimit) / guards.size.coerceAtLeast(1) else 1f
        val changed = minimized || params.x != bounds.left || params.y != bounds.top || oldFlags != params.flags || oldAlpha != params.alpha ||
            oldWidth != params.width || oldHeight != params.height
        params.x = bounds.left; params.y = bounds.top
        view.visibility = if(captureHidden) View.INVISIBLE else View.VISIBLE
        if(view.isAttachedToWindow && changed) runCatching { wm.updateViewLayout(view, params) }
        return true
    }
    fun expireSafety() {
        guards.keys.toList().forEach { protect(it) }
        if(views.none { it.visibility == View.VISIBLE } && !dragging) radar.overlayStableUntil = 0L
        updateBounds()
    }
    private fun attach(view: android.view.View, params: WindowManager.LayoutParams, value: Evaluation) {
        if(guarded(value)) { guards[view] = Guard(value, params); guards.keys.toList().forEach { protect(it) } }
        if(captureHidden) view.visibility = View.INVISIBLE
        view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> protect(view); updateBounds() }
        wm.addView(view, params); views += view; view.post { updateBounds() }
    }
    suspend fun show(values: List<ScreenEvaluation>) {
        if(values.isEmpty()) { hide(); return }
        expireSafety()
        stableMillis = values.first().evaluation.config.overlaySeconds * 1000L
        // Keep a user-opened detail and its position across identical reader updates.
        if(detail?.let { old -> values.any { it.evaluation == old } } == true) return
        if(values.size == 1 && values.single().cardBounds == null) showDetail(values.single().evaluation)
        else {
            if(detail != null) hide()
            val ids = values.map { it.evaluation.offer.id }.toSet()
            badges.keys.filter { it !in ids }.toList().forEach { id ->
                badges.remove(id)?.box?.let { box -> runCatching { wm.removeView(box) }; views.remove(box); guards.remove(box) }
            }
            values.forEach { item -> item.cardBounds?.let { showBadge(item.evaluation, it) } }
            updateBounds()
        }
    }
    private fun panelBackground(level: Level, density: Float) = android.graphics.drawable.GradientDrawable().apply {
        setColor(when(level) {
            Level.HIGH -> 0xe605603a; Level.MEDIUM -> 0xe6facc15; Level.LOW -> 0xe6b42318; Level.UNKNOWN -> 0xe6334155
        }.toInt()); cornerRadius = 14 * density
        setStroke((3 * density).toInt(), when(level) {
            Level.HIGH -> 0xff34d399; Level.MEDIUM -> 0xfffbbf24; Level.LOW -> 0xfff87171; Level.UNKNOWN -> 0xff94a3b8
        }.toInt())
    }
    private fun foreground(level: Level) = if(level == Level.MEDIUM) 0xff201a08.toInt() else 0xfffffce1.toInt()
    private fun total(value: Evaluation) = "Total: ${value.offer.totalKm?.let { "%.1f".format(java.util.Locale.US, it) } ?: "—"} km" +
        if(value.distanceOnly) "" else " · ${value.offer.totalMinutes?.let { "%.0f".format(java.util.Locale.US, it) } ?: "—"} min"
    private fun showBadge(value: Evaluation, card: ScreenBounds) {
        val metrics = realScreenMetrics(context)
        fun dp(v: Int) = (v * metrics.density).toInt()
        val width = minOf(dp(300), metrics.widthPixels - dp(24))
        val existing = badges[value.offer.id]
        if(existing != null) {
            val changed = existing.value != value
            if(changed) {
                guards.remove(existing.box)
                existing.params.width = width
                existing.params.flags = existing.params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                renderBadge(existing.box, value)
                existing.value = value
                if(guarded(value)) guards[existing.box] = Guard(value, existing.params)
                else existing.box.visibility = if(captureHidden) View.INVISIBLE else View.VISIBLE
            }
            if(!guarded(value) && !existing.moved && existing.card != card) {
                val maxY = minOf(metrics.heightPixels, card.bottom) - existing.box.height
                if(maxY >= maxOf(0, card.top)) {
                    val newY = (card.top + minOf(dp(48), card.height / 4)).coerceIn(maxOf(0, card.top), maxY)
                    // OCR bounding-box jitter must not shake the panel.
                    if(kotlin.math.abs(newY - existing.params.y) > dp(16)) {
                        existing.params.y = newY
                        runCatching { wm.updateViewLayout(existing.box, existing.params) }
                    }
                }
            }
            existing.card = card
            protect(existing.box)
            if(changed) runCatching { wm.updateViewLayout(existing.box, existing.params) }
            return
        }
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(if(value.offer.platform == Platform.INDRIVE) 6 else 10), dp(12), dp(if(value.offer.platform == Platform.INDRIVE) 6 else 10)); background = panelBackground(value.level, metrics.density)
            contentDescription = "Evaluación de oferta ${value.offer.fare.money(value.offer.country).toPlainString()}"
        }
        renderBadge(box, value)
        box.measure(android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED))
        val height = box.measuredHeight
        if(!guarded(value) && (card.height < height || card.top >= metrics.heightPixels || card.bottom <= 0)) return
        val minY = maxOf(0, card.top)
        val maxY = minOf(metrics.heightPixels, card.bottom) - height
        if(maxY < minY && !guarded(value)) return
        val params = WindowManager.LayoutParams(width, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (minOf(metrics.widthPixels - dp(8), card.right) - width).coerceIn(0, (metrics.widthPixels - width).coerceAtLeast(0))
            y = (card.top + minOf(dp(48), card.height / 4)).coerceIn(minY, maxOf(minY, maxY))
        }
        box.setOnClickListener { scope.launch { showDetail(badges[value.offer.id]?.value ?: value) } }
        makeDraggable(box, box, params, value.offer.id) { badges[value.offer.id]?.moved = true }
        try {
            attach(box, params, value); badges[value.offer.id] = Badge(value, card, box, params); holdStill()
        } catch (_: Exception) { radar.interrupt("No se pudo mostrar la tarjeta; revisa el permiso de superposición.") }
    }
    private fun renderBadge(box: LinearLayout, value: Evaluation) {
        box.removeAllViews()
        box.background = panelBackground(value.level, context.resources.displayMetrics.density)
        box.contentDescription = "Evaluación de oferta ${value.offer.fare.money(value.offer.country).toPlainString()}"
        fun label(text: String, size: Float) = TextView(context).apply { this.text = text; textSize = size; setTextColor(foreground(value.level)) }
        val inDrive = value.offer.platform == Platform.INDRIVE
        box.addView(label("${value.level.label()} · $${value.offer.fare.money(value.offer.country).toPlainString()}", if(inDrive) 18f else 20f).apply { setTypeface(typeface, android.graphics.Typeface.BOLD) })
        val km = value.offeredPerKm?.money(value.offer.country)?.toPlainString() ?: "—"
        val hour = value.offeredPerHour?.money(value.offer.country)?.toPlainString() ?: "—"
        val distance = value.offer.totalKm?.let { "%.1f".format(java.util.Locale.US, it) } ?: "—"
        box.addView(label(if(value.distanceOnly) "$$km/km  |  $distance km" else "$$km/km  |  $$hour/h", 22f).apply { setTypeface(typeface, android.graphics.Typeface.BOLD) })
        if(inDrive) {
            box.addView(label("${value.offer.paymentMethod.label} · ${value.offer.serviceType.label}", 12f))
            value.reasons.forEach { box.addView(label(it.description, 12f)) }
            box.addView(label("inDrive · Sin tiempo disponible", 12f))
        } else {
            box.addView(label(total(value), 18f))
            box.addView(label("Recogida + trayecto · ${value.offer.country.currency} · Arrastra para mover", 12f))
        }
    }
    private suspend fun showDetail(value: Evaluation) {
        hide()
        val positionOwner=prefs.owner.first()
        val config = prefs.config.first()
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(10), dp(14), dp(10)); background = panelBackground(value.level, density) }
        val metrics = realScreenMetrics(context)
        val width = minOf(dp(340), metrics.widthPixels - dp(24))
        val params = WindowManager.LayoutParams(width, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = config.overlayX.coerceIn(0, (metrics.widthPixels - width).coerceAtLeast(0))
            y = config.overlayY.coerceIn(0, (metrics.heightPixels - dp(220)).coerceAtLeast(0))
        }
        fun amount(v: java.math.BigDecimal?) = v?.money(value.offer.country)?.toPlainString() ?: "Sin datos"
        fun text(content: String, size: Float = 14f) = TextView(context).apply { text = content; textSize = size; setTextColor(foreground(value.level)); setPadding(0, dp(3), 0, dp(3)) }
        val title = text("${if(value.offer.simulated) "PRUEBA · " else ""}${value.level.label()}   ↕", 22f)
        box.addView(title)
        title.setTypeface(title.typeface, android.graphics.Typeface.BOLD)
        val distance = value.offer.totalKm?.let { "%.1f".format(java.util.Locale.US, it) } ?: "Sin datos"
        box.addView(text("$${amount(value.offer.fare)}  |  $distance km", 24f).apply { setTypeface(typeface, android.graphics.Typeface.BOLD) })
        box.addView(text("$${amount(value.offeredPerKm)}/km  |  ${value.offeredPerHour?.let { "$${amount(it)}/h" } ?: "Sin datos/h"}", 22f))
        box.addView(text("${value.offer.country.currency} · ${value.offer.platform.label}", 14f))
        val details = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        details.addView(text("Neta estimada: ${amount(value.net)} · ${total(value)}"))
        if(value.offer.platform == Platform.INDRIVE) {
            details.addView(text("${value.offer.paymentMethod.label} · ${value.offer.serviceType.label}"))
            details.addView(text("Recogida: ${value.offer.pickupKm ?: "—"} km · Trayecto: ${value.offer.tripKm ?: "—"} km\ninDrive no muestra tiempo: evaluación por kilómetro."))
        } else details.addView(text("Recogida: ${value.offer.pickupKm ?: "—"} km / ${value.offer.pickupMinutes ?: "—"} min\nTrayecto: ${value.offer.tripKm ?: "—"} km / ${value.offer.tripMinutes ?: "—"} min"))
        value.reasons.forEach { details.addView(text(it.description)) }
        details.addView(text("Ingreso: ${amount(value.income)} · Energía: ${amount(value.energyCost)}\nMantenimiento: ${amount(value.maintenanceCost)}"))
        if (!value.offer.simulated) details.addView(Button(context).apply {
            text = "Guardar pendiente"
            setOnClickListener { scope.launch(OwnerScope(positionOwner)) { runCatching { ledger.pending(value) }.onFailure { Toast.makeText(context, it.message, Toast.LENGTH_LONG).show() }; hide() } }
        })
        if (!value.offer.simulated) details.addView(Button(context).apply {
            text = "Ajustar ingreso final"
            setOnClickListener { scope.launch(OwnerScope(positionOwner)) {
                runCatching {
                    ledger.pending(value)
                    context.startActivity(Intent(context, MainActivity::class.java).putExtra("edit_trip", value.offer.id)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                }.onFailure { Toast.makeText(context, it.message, Toast.LENGTH_LONG).show() }
                hide()
            } }
        })
        box.addView(details)
        val actions = LinearLayout(context)
        actions.addView(Button(context).apply { text = "Detalle"; setOnClickListener { details.visibility = if (details.visibility == View.VISIBLE) View.GONE else View.VISIBLE; protect(box) } }, LinearLayout.LayoutParams(0, dp(48), 1f))
        actions.addView(Button(context).apply { text = "Cerrar"; setOnClickListener { dismiss(value.offer.id) } }, LinearLayout.LayoutParams(0, dp(48), 1f))
        box.addView(actions)
        title.contentDescription = "Arrastra para mover la tarjeta"
        makeDraggable(box, box, params, value.offer.id) { scope.launch(OwnerScope(positionOwner)) { prefs.savePosition(params.x, params.y,positionOwner) } }
        try { attach(box, params, value); detail = value; holdStill() } catch (_: Exception) { radar.interrupt("No se pudo mostrar la tarjeta; revisa el permiso de superposición.") }
    }
    private fun makeDraggable(handle: View, box: View, params: WindowManager.LayoutParams, offerId: String, moved: () -> Unit) {
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var movedEnough = false
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if(handle.isAttachedToWindow) handle.performClick()
                return true
            }
            override fun onDoubleTap(e: MotionEvent) = true
            override fun onDoubleTapEvent(e: MotionEvent): Boolean {
                if(e.actionMasked == MotionEvent.ACTION_UP && handle.isAttachedToWindow) dismiss(offerId)
                return true
            }
        })
        handle.setOnTouchListener { view, event ->
            if(event.actionMasked == MotionEvent.ACTION_MOVE && !movedEnough &&
                (kotlin.math.abs(event.rawX - downX) > slop || kotlin.math.abs(event.rawY - downY) > slop)) {
                movedEnough = true
                MotionEvent.obtain(event).also { cancel ->
                    cancel.action = MotionEvent.ACTION_CANCEL
                    gestures.onTouchEvent(cancel)
                    cancel.recycle()
                }
            }
            if(!movedEnough || event.actionMasked == MotionEvent.ACTION_DOWN) gestures.onTouchEvent(event)
            when(event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    dragging = true; movedEnough = false
                    holdStill()
                    downX = event.rawX; downY = event.rawY; startX = params.x; startY = params.y; true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    if(kotlin.math.abs(event.rawX - downX) > slop || kotlin.math.abs(event.rawY - downY) > slop) movedEnough = true
                    if(!movedEnough) return@setOnTouchListener true
                    val metrics = realScreenMetrics(context)
                    params.x = (startX + event.rawX - downX).toInt().coerceIn(0, (metrics.widthPixels - box.width).coerceAtLeast(0))
                    params.y = (startY + event.rawY - downY).toInt().coerceIn(0, (metrics.heightPixels - box.height).coerceAtLeast(0))
                    protect(box)
                    runCatching { wm.updateViewLayout(box, params) }; box.post { updateBounds() }; true
                }
                android.view.MotionEvent.ACTION_UP -> {
                    dragging = false; holdStill()
                    if(movedEnough) moved()
                    true
                }
                android.view.MotionEvent.ACTION_CANCEL -> { dragging = false; holdStill(); if(movedEnough) moved(); true }
                else -> false
            }
        }
    }
}
@Suppress("DEPRECATION")
fun realScreenMetrics(context: Context) = android.util.DisplayMetrics().also { context.getSystemService(WindowManager::class.java).defaultDisplay.getRealMetrics(it) }
fun Level.label() = when(this) { Level.HIGH -> "Conviene"; Level.MEDIUM -> "Aceptable"; Level.LOW -> "No conviene"; Level.UNKNOWN -> "Datos incompletos" }
