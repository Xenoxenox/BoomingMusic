package com.mardous.booming.ui.component.views

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.graphics.drawable.toDrawable
import com.mardous.booming.R
import com.mardous.booming.core.model.audioprofile.AudioProfileState
import com.mardous.booming.core.model.audioprofile.HighlightSegment
import com.mardous.booming.core.model.audioprofile.HighlightTimelineController
import com.mardous.booming.extensions.dp
import kotlin.math.abs

/**
 * Full-width floating Zoom Strip overlay anchored directly above [MusicSlider] (ADR-0003).
 * Provides second-level scrubbing across `2m` / `10m` / `30m` windows without altering any of
 * the seven Now Playing XML layouts.
 */
class WaveformZoomPopup(
    private val context: Context,
    private val listener: Listener
) {
    interface Listener {
        fun onZoomScrubStart(positionMs: Long)
        fun onZoomScrubPreview(positionMs: Long, durationMs: Long)
        fun onZoomScrubEnd(positionMs: Long)
        fun onZoomScrubCancel(restorePositionMs: Long)
        fun onZoomHighlightJump(targetMs: Long)
        fun onZoomDismissed()
    }

    private val controller = HighlightTimelineController()
    private val anchorLocation = IntArray(2)

    private var popupWindow: PopupWindow? = null
    private var selectedSpan: HighlightTimelineController.ZoomSpan = HighlightTimelineController.ZoomSpan.TenMinutes
    private var palette: WaveformColorPalette = WaveformColorResolver.resolve(
        scheme = com.mardous.booming.core.model.player.PlayerColorScheme.Unspecified
    )
    private var audioProfileState: AudioProfileState = AudioProfileState.Idle
    private var longAudioThresholdMs: Long = HighlightTimelineController.DEFAULT_LONG_AUDIO_THRESHOLD_MS
    private var durationMs: Long = 0L
    private var positionMs: Long = 0L
    private var windowCenterMs: Long = 0L

    private var isExternalDragging = false
    private var externalDragStartRawX = 0f
    private var externalDragStartFraction = 0.5
    private var externalDragPreScrubPositionMs = 0L
    private var externalLastHighlight: HighlightSegment? = null

    private lateinit var cardRoot: LinearLayout
    private lateinit var timestampView: TextView
    private lateinit var segmentDetailView: TextView
    private lateinit var closeButton: ImageButton
    private lateinit var zoomWaveformView: ZoomWaveformView
    private lateinit var windowStartView: TextView
    private lateinit var windowEndView: TextView
    private lateinit var navHopRow: LinearLayout
    private lateinit var prevHighlightButton: ImageButton
    private lateinit var nextHighlightButton: ImageButton
    private val spanChips = LinkedHashMap<HighlightTimelineController.ZoomSpan, TextView>()

    val isShowing: Boolean
        get() = popupWindow?.isShowing == true

    fun show(
        anchor: View,
        palette: WaveformColorPalette,
        audioProfileState: AudioProfileState,
        positionMs: Long,
        durationMs: Long,
        longAudioThresholdMs: Long,
        centerMs: Long = positionMs,
        fromActiveTouch: Boolean = false
    ) {
        this.palette = palette
        this.audioProfileState = audioProfileState
        this.durationMs = durationMs.coerceAtLeast(0L)
        this.positionMs = if (this.durationMs > 0L) positionMs.coerceIn(0L, this.durationMs) else 0L
        this.windowCenterMs = if (this.durationMs > 0L) centerMs.coerceIn(0L, this.durationMs) else 0L
        this.longAudioThresholdMs = longAudioThresholdMs

        ensureContentView()
        applyPalette()
        refreshContent(recenterIfOutOfBounds = false)

        val screenWidth = context.resources.displayMetrics.widthPixels
        val marginPx = POPUP_HORIZONTAL_MARGIN_DP.dp(context)
        val popupWidth = (screenWidth - marginPx * 2).coerceAtLeast(200.dp(context))

        cardRoot.measure(
            View.MeasureSpec.makeMeasureSpec(popupWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val popupHeight = cardRoot.measuredHeight

        anchor.getLocationInWindow(anchorLocation)
        val x = marginPx
        val y = (anchorLocation[1] - popupHeight - POPUP_ANCHOR_GAP_DP.dp(context))
            .coerceAtLeast(POPUP_TOP_SAFE_MARGIN_DP.dp(context))

        val window = popupWindow ?: PopupWindow(
            cardRoot,
            popupWidth,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            !fromActiveTouch
        ).apply {
            setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
            isOutsideTouchable = true
            elevation = 12.dp(context).toFloat()
            setOnDismissListener {
                isExternalDragging = false
                listener.onZoomDismissed()
            }
            popupWindow = this
        }

        window.width = popupWidth
        window.height = ViewGroup.LayoutParams.WRAP_CONTENT
        window.isFocusable = !fromActiveTouch

        if (window.isShowing) {
            window.update(x, y, popupWidth, popupHeight)
        } else {
            window.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y)
        }
    }

    fun updateState(
        palette: WaveformColorPalette,
        audioProfileState: AudioProfileState,
        positionMs: Long,
        durationMs: Long,
        longAudioThresholdMs: Long
    ) {
        this.palette = palette
        this.audioProfileState = audioProfileState
        this.durationMs = durationMs.coerceAtLeast(0L)
        this.longAudioThresholdMs = longAudioThresholdMs
        if (!zoomWaveformView.isScrubbing && !isExternalDragging) {
            this.positionMs = if (this.durationMs > 0L) positionMs.coerceIn(0L, this.durationMs) else 0L
        }
        if (isShowing) {
            applyPalette()
            refreshContent(recenterIfOutOfBounds = !zoomWaveformView.isScrubbing && !isExternalDragging)
        }
    }

    fun beginExternalDrag(initialRawX: Float, centerMs: Long) {
        if (!isShowing) return
        isExternalDragging = true
        externalDragStartRawX = initialRawX
        externalDragPreScrubPositionMs = positionMs
        windowCenterMs = if (durationMs > 0L) centerMs.coerceIn(0L, durationMs) else 0L
        positionMs = windowCenterMs
        refreshContent(recenterIfOutOfBounds = false)
        val model = zoomWaveformView.currentModel
        externalDragStartFraction = model?.playheadFraction ?: 0.5
        externalLastHighlight = currentHighlightAt(positionMs)
        listener.onZoomScrubStart(externalDragPreScrubPositionMs)
        listener.onZoomScrubPreview(positionMs, effectiveDurationMs())
    }

    fun updateExternalDrag(rawX: Float) {
        if (!isExternalDragging || !isShowing) return
        val model = zoomWaveformView.currentModel ?: return
        val stripWidth = zoomWaveformView.usableWidthPx().coerceAtLeast(
            (context.resources.displayMetrics.widthPixels - 56.dp(context)).toFloat()
        )
        val deltaFraction = ((rawX - externalDragStartRawX) / stripWidth).toDouble()
        val targetFraction = (externalDragStartFraction + deltaFraction).coerceIn(0.0, 1.0)
        val newPos = controller.zoomTouchToPositionMs(targetFraction, model.windowStartMs, model.windowEndMs)
        handleScrubPositionChanged(newPos, isExternal = true)
    }

    fun endExternalDrag() {
        if (!isExternalDragging) return
        isExternalDragging = false
        externalLastHighlight = null
        val committed = positionMs
        listener.onZoomScrubEnd(committed)
        popupWindow?.let { window ->
            if (window.isShowing && !window.isFocusable) {
                window.isFocusable = true
                window.update()
            }
        }
    }

    fun cancelExternalDrag() {
        if (!isExternalDragging) return
        isExternalDragging = false
        externalLastHighlight = null
        positionMs = externalDragPreScrubPositionMs
        refreshContent(recenterIfOutOfBounds = true)
        listener.onZoomScrubCancel(externalDragPreScrubPositionMs)
    }

    fun dismiss() {
        isExternalDragging = false
        popupWindow?.let {
            if (it.isShowing) {
                it.dismiss()
            }
        }
    }

    private fun ensureContentView() {
        if (::cardRoot.isInitialized) return

        val padH = 14.dp(context)
        val padV = 12.dp(context)
        cardRoot = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, padV, padH, padV)
            clipToPadding = false
        }

        // Header row: timestamp + highlight badge on left, span chips + close button on right
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val infoColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        timestampView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            paint.isFakeBoldText = true
            fontFeatureSettings = "tnum"
            maxLines = 1
        }
        segmentDetailView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            fontFeatureSettings = "tnum"
            maxLines = 1
        }
        infoColumn.addView(timestampView)
        infoColumn.addView(segmentDetailView)

        val chipGroup = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        for (span in HighlightTimelineController.ZoomSpan.entries) {
            val chip = TextView(context).apply {
                text = span.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                paint.isFakeBoldText = true
                gravity = Gravity.CENTER
                val chipHPad = 9.dp(context)
                val chipVPad = 4.dp(context)
                setPadding(chipHPad, chipVPad, chipHPad, chipVPad)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = 4.dp(context)
                }
                setOnClickListener {
                    if (selectedSpan != span) {
                        selectedSpan = span
                        windowCenterMs = positionMs
                        applyPalette()
                        refreshContent(recenterIfOutOfBounds = false)
                    }
                }
            }
            spanChips[span] = chip
            chipGroup.addView(chip)
        }

        closeButton = ImageButton(context).apply {
            setImageResource(R.drawable.ic_close_24dp)
            contentDescription = context.getString(R.string.close_zoom_strip)
            background = createBorderlessRipple()
            val size = 30.dp(context)
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginStart = 2.dp(context)
            }
            setPadding(5.dp(context), 5.dp(context), 5.dp(context), 5.dp(context))
            setOnClickListener { dismiss() }
        }

        headerRow.addView(infoColumn)
        headerRow.addView(chipGroup)
        headerRow.addView(closeButton)
        cardRoot.addView(headerRow)

        // High-resolution zoomed waveform body
        zoomWaveformView = ZoomWaveformView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ZOOM_WAVEFORM_HEIGHT_DP.dp(context)
            ).apply {
                topMargin = 10.dp(context)
                bottomMargin = 6.dp(context)
            }
        }
        cardRoot.addView(zoomWaveformView)

        // Footer row: window start, quick prev/next highlight hops, window end
        val footerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        windowStartView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            fontFeatureSettings = "tnum"
            maxLines = 1
        }
        windowEndView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            fontFeatureSettings = "tnum"
            maxLines = 1
        }

        navHopRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        prevHighlightButton = ImageButton(context).apply {
            setImageResource(R.drawable.ic_arrow_forward_24dp)
            rotation = 180f
            contentDescription = context.getString(R.string.previous_highlight_segment)
            background = createBorderlessRipple()
            val w = 32.dp(context)
            val h = 24.dp(context)
            layoutParams = LinearLayout.LayoutParams(w, h)
            setPadding(6.dp(context), 2.dp(context), 6.dp(context), 2.dp(context))
            setOnClickListener { jumpToHighlight(next = false) }
        }
        nextHighlightButton = ImageButton(context).apply {
            setImageResource(R.drawable.ic_arrow_forward_24dp)
            contentDescription = context.getString(R.string.next_highlight_segment)
            background = createBorderlessRipple()
            val w = 32.dp(context)
            val h = 24.dp(context)
            layoutParams = LinearLayout.LayoutParams(w, h).apply {
                marginStart = 8.dp(context)
            }
            setPadding(6.dp(context), 2.dp(context), 6.dp(context), 2.dp(context))
            setOnClickListener { jumpToHighlight(next = true) }
        }
        navHopRow.addView(prevHighlightButton)
        navHopRow.addView(nextHighlightButton)

        footerRow.addView(windowStartView)
        footerRow.addView(navHopRow)
        footerRow.addView(windowEndView)
        cardRoot.addView(footerRow)
    }

    private fun createBorderlessRipple() = context.obtainStyledAttributes(
        intArrayOf(android.R.attr.selectableItemBackgroundBorderless)
    ).let { typed ->
        val drawable = typed.getDrawable(0)
        typed.recycle()
        drawable
    }

    private fun applyPalette() {
        if (!::cardRoot.isInitialized) return
        cardRoot.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 18.dp(context).toFloat()
            setColor(palette.surfaceContainerColor)
            setStroke(
                1.dp(context),
                WaveformColorResolver.withAlpha(palette.onSurfaceColor, 0.14f)
            )
        }
        timestampView.setTextColor(palette.onSurfaceColor)
        closeButton.setColorFilter(palette.onSurfaceColor)
        windowStartView.setTextColor(palette.onSurfaceVariantColor)
        windowEndView.setTextColor(palette.onSurfaceVariantColor)
        prevHighlightButton.setColorFilter(palette.onSurfaceColor)
        nextHighlightButton.setColorFilter(palette.onSurfaceColor)

        val visibleHighlights = currentVisibleHighlights()
        val chipSelectedBg = if (visibleHighlights.isNotEmpty()) {
            palette.highlightAccentColor
        } else {
            palette.emphasisColor
        }
        val chipSelectedText = if (WaveformColorResolver.relativeLuminance(chipSelectedBg) >= 0.35) {
            0xFF141218.toInt()
        } else {
            0xFFFFFFFF.toInt()
        }

        for ((span, chip) in spanChips) {
            val isSelected = span == selectedSpan
            chip.setTextColor(if (isSelected) chipSelectedText else palette.onSurfaceColor)
            chip.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f
                if (isSelected) {
                    setColor(chipSelectedBg)
                } else {
                    setColor(WaveformColorResolver.withAlpha(palette.onSurfaceColor, 0.08f))
                }
            }
        }
        zoomWaveformView.invalidate()
    }

    private fun refreshContent(recenterIfOutOfBounds: Boolean) {
        if (!::cardRoot.isInitialized) return
        val effectiveDuration = effectiveDurationMs()
        val ready = audioProfileState as? AudioProfileState.Ready
        val barCount = zoomWaveformView.resolvedBarCount()

        if (recenterIfOutOfBounds) {
            val currentWindow = controller.computeZoomWindow(windowCenterMs, effectiveDuration, selectedSpan)
            if (positionMs < currentWindow.startMs || positionMs > currentWindow.endMs) {
                windowCenterMs = positionMs
            }
        }

        val stripModel = controller.buildZoomStrip(
            centerMs = windowCenterMs,
            positionMs = positionMs,
            durationMs = effectiveDuration,
            span = selectedSpan,
            profile = ready?.profile,
            highlights = ready?.highlights.orEmpty(),
            barCount = barCount,
            longAudioThresholdMs = longAudioThresholdMs
        )
        zoomWaveformView.updateModel(
            model = stripModel,
            isPlaceholder = ready == null || ready.profile.rmsBuckets.isEmpty()
        )

        timestampView.text = controller.formatDuration(positionMs)
        val activeHighlight = currentHighlightAt(positionMs)
        if (activeHighlight != null) {
            val label = context.getString(R.string.highlight_segment_label, activeHighlight.index)
            val range = "${controller.formatDuration(activeHighlight.startMs)}–${controller.formatDuration(activeHighlight.endMs)}"
            segmentDetailView.text = "$label · $range"
            segmentDetailView.setTextColor(palette.highlightAccentColor)
        } else {
            val windowRange = "${controller.formatDuration(stripModel.windowStartMs)} – ${controller.formatDuration(stripModel.windowEndMs)}"
            segmentDetailView.text = windowRange
            segmentDetailView.setTextColor(palette.onSurfaceVariantColor)
        }

        windowStartView.text = controller.formatDuration(stripModel.windowStartMs)
        windowEndView.text = controller.formatDuration(stripModel.windowEndMs)

        val visibleHighlights = currentVisibleHighlights()
        val showHops = visibleHighlights.isNotEmpty()
        navHopRow.visibility = if (showHops) View.VISIBLE else View.INVISIBLE
        if (showHops) {
            val hasPrev = controller.previousHighlightTargetMs(
                positionMs = positionMs,
                durationMs = effectiveDuration,
                highlights = visibleHighlights,
                longAudioThresholdMs = longAudioThresholdMs
            ) != null
            val hasNext = controller.nextHighlightTargetMs(
                positionMs = positionMs,
                durationMs = effectiveDuration,
                highlights = visibleHighlights,
                longAudioThresholdMs = longAudioThresholdMs
            ) != null
            prevHighlightButton.isEnabled = hasPrev
            prevHighlightButton.alpha = if (hasPrev) 1f else 0.32f
            nextHighlightButton.isEnabled = hasNext
            nextHighlightButton.alpha = if (hasNext) 1f else 0.32f
        }
    }

    private fun jumpToHighlight(next: Boolean) {
        val effectiveDuration = effectiveDurationMs()
        val highlights = (audioProfileState as? AudioProfileState.Ready)?.highlights.orEmpty()
        val targetMs = if (next) {
            controller.nextHighlightTargetMs(
                positionMs = positionMs,
                durationMs = effectiveDuration,
                highlights = highlights,
                longAudioThresholdMs = longAudioThresholdMs
            )
        } else {
            controller.previousHighlightTargetMs(
                positionMs = positionMs,
                durationMs = effectiveDuration,
                highlights = highlights,
                longAudioThresholdMs = longAudioThresholdMs
            )
        } ?: return

        positionMs = targetMs
        windowCenterMs = targetMs
        refreshContent(recenterIfOutOfBounds = false)
        listener.onZoomHighlightJump(targetMs)
    }

    private fun handleScrubPositionChanged(newPosMs: Long, isExternal: Boolean) {
        val previous = if (isExternal) externalLastHighlight else zoomWaveformView.lastScrubHighlight
        val current = currentHighlightAt(newPosMs)
        if (controller.shouldTriggerHighlightHaptic(previous, current)) {
            zoomWaveformView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        if (isExternal) {
            externalLastHighlight = current
        } else {
            zoomWaveformView.lastScrubHighlight = current
        }
        positionMs = newPosMs
        refreshContent(recenterIfOutOfBounds = false)
        listener.onZoomScrubPreview(newPosMs, effectiveDurationMs())
    }

    private fun effectiveDurationMs(): Long {
        if (durationMs > 0L) return durationMs
        return (audioProfileState as? AudioProfileState.Ready)?.profile?.durationMs?.coerceAtLeast(0L) ?: 0L
    }

    private fun currentVisibleHighlights(): List<HighlightSegment> {
        val highlights = (audioProfileState as? AudioProfileState.Ready)?.highlights.orEmpty()
        return controller.filterVisibleHighlights(effectiveDurationMs(), highlights, longAudioThresholdMs)
    }

    private fun currentHighlightAt(posMs: Long): HighlightSegment? {
        val highlights = (audioProfileState as? AudioProfileState.Ready)?.highlights.orEmpty()
        return controller.findHighlightAt(posMs, effectiveDurationMs(), highlights, longAudioThresholdMs)
    }

    private inner class ZoomWaveformView(context: Context) : View(context) {
        private val barDrawer = WaveformBarDrawer()
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        private val barWidthPx = ZOOM_BAR_WIDTH_DP.dp(context).toFloat().coerceAtLeast(2f)
        private val minGapPx = ZOOM_MIN_GAP_DP.dp(context).toFloat().coerceAtLeast(1f)
        private val minDotHeightPx = ZOOM_MIN_DOT_HEIGHT_DP.dp(context).toFloat().coerceAtLeast(barWidthPx)
        private val maxBarHeightPx = ZOOM_MAX_BAR_HEIGHT_DP.dp(context).toFloat()
        private val highlightCapBonusPx = 1.dp(context).toFloat()
        private val playheadWidthPx = 2.dp(context).toFloat()
        private val playheadRect = RectF()
        private val playheadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        var currentModel: HighlightTimelineController.ZoomStripModel? = null
            private set
        private var isPlaceholder = true
        var isScrubbing = false
            private set
        var lastScrubHighlight: HighlightSegment? = null
        private var preScrubPositionMs = 0L
        private var downX = 0f
        private var moved = false

        fun usableWidthPx(): Float = (width - paddingStart - paddingEnd).coerceAtLeast(0).toFloat()

        fun resolvedBarCount(): Int {
            val usable = usableWidthPx()
            return if (usable > 0f) {
                barDrawer.computeBarCount(
                    usableWidthPx = usable,
                    barWidthPx = barWidthPx,
                    minGapPx = minGapPx,
                    minCount = MIN_ZOOM_BARS,
                    maxCount = MAX_ZOOM_BARS
                )
            } else {
                DEFAULT_ZOOM_BARS
            }
        }

        fun updateModel(model: HighlightTimelineController.ZoomStripModel, isPlaceholder: Boolean) {
            this.currentModel = model
            this.isPlaceholder = isPlaceholder
            invalidate()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            post { if (isShowing) refreshContent(recenterIfOutOfBounds = false) }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val model = currentModel ?: return
            val usableWidth = usableWidthPx()
            val usableHeight = (height - paddingTop - paddingBottom).toFloat()
            if (usableWidth <= 0f || usableHeight <= 0f) return

            val hasHighlights = currentVisibleHighlights().isNotEmpty()
            val centerY = paddingTop + usableHeight * 0.5f

            barDrawer.drawBars(
                canvas = canvas,
                startX = paddingStart.toFloat(),
                usableWidthPx = usableWidth,
                centerY = centerY,
                maxAllowedHeightPx = (usableHeight - 6.dp(context)).coerceAtLeast(minDotHeightPx),
                barCount = model.barCount,
                barWidthPx = barWidthPx,
                minDotHeightPx = minDotHeightPx,
                maxBarHeightPx = maxBarHeightPx,
                highlightCapBonusPx = highlightCapBonusPx,
                barHeights = model.barHeights,
                barHighlights = model.barHighlights,
                hasHighlights = hasHighlights,
                playedFraction = model.playheadFraction,
                palette = palette,
                isPlaceholder = isPlaceholder
            )

            // Crisp playhead marker across the zoomed window
            val playheadX = paddingStart + usableWidth * model.playheadFraction.coerceIn(0.0, 1.0).toFloat()
            val markerHalfHeight = (usableHeight * 0.44f).coerceAtLeast(minDotHeightPx)
            playheadPaint.color = palette.onSurfaceColor
            playheadRect.set(
                playheadX - playheadWidthPx * 0.5f,
                centerY - markerHalfHeight,
                playheadX + playheadWidthPx * 0.5f,
                centerY + markerHalfHeight
            )
            canvas.drawRoundRect(playheadRect, playheadWidthPx * 0.5f, playheadWidthPx * 0.5f, playheadPaint)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            val model = currentModel ?: return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    isScrubbing = true
                    moved = false
                    downX = event.x
                    preScrubPositionMs = positionMs
                    lastScrubHighlight = currentHighlightAt(preScrubPositionMs)
                    listener.onZoomScrubStart(preScrubPositionMs)

                    val fraction = xToFraction(event.x)
                    val newPos = controller.zoomTouchToPositionMs(fraction, model.windowStartMs, model.windowEndMs)
                    handleScrubPositionChanged(newPos, isExternal = false)
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (!isScrubbing) return false
                    if (abs(event.x - downX) > touchSlop) {
                        moved = true
                    }
                    val fraction = xToFraction(event.x)
                    val newPos = controller.zoomTouchToPositionMs(fraction, model.windowStartMs, model.windowEndMs)
                    handleScrubPositionChanged(newPos, isExternal = false)
                    return true
                }

                MotionEvent.ACTION_UP -> {
                    if (!isScrubbing) return false
                    isScrubbing = false
                    lastScrubHighlight = null
                    if (!moved) performClick()
                    listener.onZoomScrubEnd(positionMs)
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return true
                }

                MotionEvent.ACTION_CANCEL -> {
                    if (!isScrubbing) return false
                    isScrubbing = false
                    lastScrubHighlight = null
                    positionMs = preScrubPositionMs
                    refreshContent(recenterIfOutOfBounds = false)
                    listener.onZoomScrubCancel(preScrubPositionMs)
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        override fun performClick(): Boolean = super.performClick()

        private fun xToFraction(x: Float): Double {
            val usable = usableWidthPx().coerceAtLeast(1f)
            return ((x - paddingStart) / usable).toDouble().coerceIn(0.0, 1.0)
        }
    }

    companion object {
        private const val POPUP_HORIZONTAL_MARGIN_DP = 12
        private const val POPUP_ANCHOR_GAP_DP = 8
        private const val POPUP_TOP_SAFE_MARGIN_DP = 12
        private const val ZOOM_WAVEFORM_HEIGHT_DP = 48
        private const val ZOOM_BAR_WIDTH_DP = 2.2f
        private const val ZOOM_MIN_GAP_DP = 1.4f
        private const val ZOOM_MIN_DOT_HEIGHT_DP = 3f
        private const val ZOOM_MAX_BAR_HEIGHT_DP = 36f
        private const val MIN_ZOOM_BARS = 80
        private const val DEFAULT_ZOOM_BARS = 88
        private const val MAX_ZOOM_BARS = 96
    }
}
