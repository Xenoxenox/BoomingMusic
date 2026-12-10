package com.mardous.booming.ui.component.views

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.PopupWindow
import android.widget.TextView
import com.mardous.booming.R
import com.mardous.booming.core.model.audioprofile.AudioProfileState
import com.mardous.booming.core.model.audioprofile.EnergyProfile
import com.mardous.booming.core.model.audioprofile.HighlightSegment
import com.mardous.booming.core.model.audioprofile.HighlightTimelineController
import com.mardous.booming.extensions.dp
import com.mardous.booming.extensions.resources.onSurfaceColor
import com.mardous.booming.extensions.resources.surfaceColor

/**
 * Custom symmetric vertical-bar waveform seekbar driven by [HighlightTimelineController].
 * Supports immediate placeholder scrubbing, two-layer contrast rendering for Highlight Segments,
 * unclipped scrub tooltip pills, boundary haptic ticks, and upward-drag Zoom Strip transfer.
 */
class WaveformSeekBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    interface InteractionListener {
        fun onScrubStart(positionMs: Long)
        fun onScrubPreview(positionMs: Long, durationMs: Long)
        fun onScrubEnd(positionMs: Long)
        fun onScrubCancel(restorePositionMs: Long)
        fun onRequestZoomStrip(
            centerMs: Long,
            preScrubPositionMs: Long,
            initialRawX: Float,
            upwardDp: Float
        ): Boolean
        fun onZoomDragMove(rawX: Float, upwardDp: Float)
        fun onZoomDragEnd()
        fun onZoomDragCancel()
    }

    private val controller = HighlightTimelineController()
    private val barDrawer = WaveformBarDrawer()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val preferredHeightPx = PREFERRED_HEIGHT_DP.dp(context)
    private val barWidthPx = BAR_WIDTH_DP.dp(context).toFloat().coerceAtLeast(2f)
    private val minGapPx = MIN_GAP_DP.dp(context).toFloat().coerceAtLeast(1.5f)
    private val minDotHeightPx = MIN_DOT_HEIGHT_DP.dp(context).toFloat().coerceAtLeast(barWidthPx)
    private val maxBarHeightPx = MAX_BAR_HEIGHT_DP.dp(context).toFloat()
    private val highlightCapBonusPx = HIGHLIGHT_CAP_BONUS_DP.dp(context).toFloat()

    private var palette: WaveformColorPalette = WaveformColorResolver.resolve(
        scheme = com.mardous.booming.core.model.player.PlayerColorScheme.Unspecified,
        fallbackSurfaceColor = context.surfaceColor(),
        fallbackOnSurfaceColor = context.onSurfaceColor()
    )

    private var audioProfileState: AudioProfileState = AudioProfileState.Idle
    private var longAudioThresholdMs: Long = HighlightTimelineController.DEFAULT_LONG_AUDIO_THRESHOLD_MS
    private var durationMs: Long = 0L
    private var positionMs: Long = 0L
    private var barCount: Int = DEFAULT_BAR_COUNT
    private var timelineModel: HighlightTimelineController.TimelineModel? = null

    private var interactionListener: InteractionListener? = null

    private var isScrubbing = false
    val isActivelyScrubbing: Boolean
        get() = isScrubbing
    private var isDraggingHorizontal = false
    private var hasTransferredToZoom = false
    private var downX = 0f
    private var downY = 0f
    private var scrubPositionMs = 0L
    private var preScrubPositionMs = 0L
    private var lastScrubHighlight: HighlightSegment? = null

    private var loadingAnimator: ValueAnimator? = null
    private var placeholderAlphaScale: Float = 1f

    private var tooltipPopup: PopupWindow? = null
    private var tooltipTextView: TextView? = null
    private val anchorLocation = IntArray(2)

    init {
        isFocusable = true
        isClickable = true
        contentDescription = context.getString(R.string.seek_bar_style_waveform)
        rebuildTimeline()
    }

    fun setInteractionListener(listener: InteractionListener?) {
        this.interactionListener = listener
    }

    fun setColorPalette(palette: WaveformColorPalette) {
        if (this.palette == palette) return
        this.palette = palette
        updateTooltipAppearance()
        invalidate()
    }

    fun setAudioProfileState(
        state: AudioProfileState,
        longAudioThresholdMs: Long = HighlightTimelineController.DEFAULT_LONG_AUDIO_THRESHOLD_MS
    ) {
        val stateChanged = this.audioProfileState != state || this.longAudioThresholdMs != longAudioThresholdMs
        this.audioProfileState = state
        this.longAudioThresholdMs = longAudioThresholdMs
        if (stateChanged) {
            updateLoadingAnimation()
            rebuildTimeline()
            invalidate()
        }
    }

    fun setProgressMillis(positionMs: Long, durationMs: Long, forceUpdateDuringScrub: Boolean = false) {
        val safeDuration = durationMs.coerceAtLeast(0L)
        val safePosition = if (safeDuration > 0L) positionMs.coerceIn(0L, safeDuration) else 0L
        if (this.durationMs == safeDuration && this.positionMs == safePosition && !forceUpdateDuringScrub) {
            return
        }
        this.durationMs = safeDuration
        if (!isScrubbing || forceUpdateDuringScrub) {
            this.positionMs = safePosition
            if (forceUpdateDuringScrub) {
                scrubPositionMs = safePosition
            }
            rebuildTimeline()
            invalidate()
        }
    }

    fun getCurrentTimelineModel(): HighlightTimelineController.TimelineModel? = timelineModel

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredWidth = paddingStart + paddingEnd + (DEFAULT_BAR_COUNT * (barWidthPx + minGapPx)).toInt()
        val desiredHeight = paddingTop + paddingBottom + preferredHeightPx
        setMeasuredDimension(
            resolveSize(desiredWidth, widthMeasureSpec),
            resolveSize(desiredHeight, heightMeasureSpec)
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val usableWidth = (w - paddingStart - paddingEnd).coerceAtLeast(0).toFloat()
        val newBarCount = barDrawer.computeBarCount(
            usableWidthPx = usableWidth,
            barWidthPx = barWidthPx,
            minGapPx = minGapPx,
            minCount = MIN_BAR_COUNT,
            maxCount = MAX_BAR_COUNT
        )
        if (newBarCount != barCount || timelineModel == null) {
            barCount = newBarCount
            rebuildTimeline()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateLoadingAnimation()
    }

    override fun onDetachedFromWindow() {
        stopLoadingAnimation()
        cancelActiveScrub()
        super.onDetachedFromWindow()
    }

    /**
     * Cancels any active scrub or zoom drag session cleanly, restoring the pre-scrub position
     * without emitting a seek commit.
     */
    fun cancelActiveScrub() {
        dismissTooltip()
        if (!isScrubbing) return
        isScrubbing = false
        isDraggingHorizontal = false
        lastScrubHighlight = null

        if (hasTransferredToZoom) {
            hasTransferredToZoom = false
            interactionListener?.onZoomDragCancel()
        } else {
            positionMs = preScrubPositionMs
            rebuildTimeline()
            invalidate()
            interactionListener?.onScrubCancel(preScrubPositionMs)
        }
        parent?.requestDisallowInterceptTouchEvent(false)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val usableWidth = (width - paddingStart - paddingEnd).toFloat()
        val usableHeight = (height - paddingTop - paddingBottom).toFloat()
        if (usableWidth <= 0f || usableHeight <= 0f) return

        val model = timelineModel ?: return
        val readyState = audioProfileState as? AudioProfileState.Ready
        val isPlaceholder = readyState == null || readyState.profile.rmsBuckets.isEmpty()

        barDrawer.drawBars(
            canvas = canvas,
            startX = paddingStart.toFloat(),
            usableWidthPx = usableWidth,
            centerY = paddingTop + usableHeight * 0.5f,
            maxAllowedHeightPx = (usableHeight - 2.dp(context)).coerceAtLeast(minDotHeightPx),
            barCount = model.barCount,
            barWidthPx = barWidthPx,
            minDotHeightPx = minDotHeightPx,
            maxBarHeightPx = maxBarHeightPx,
            highlightCapBonusPx = highlightCapBonusPx,
            barHeights = model.barHeights,
            barHighlights = model.barHighlights,
            hasHighlights = model.visibleHighlights.isNotEmpty(),
            playedFraction = model.playedFraction,
            palette = palette,
            isPlaceholder = isPlaceholder,
            placeholderAlphaScale = if (audioProfileState is AudioProfileState.Loading) placeholderAlphaScale else 1f
        )
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                isScrubbing = true
                isDraggingHorizontal = false
                hasTransferredToZoom = false
                downX = event.x
                downY = event.y
                preScrubPositionMs = currentEffectivePositionMs()

                val fraction = xToFraction(event.x)
                val scrubState = evaluateScrub(fraction, previousHighlight = null)
                lastScrubHighlight = scrubState.activeHighlight
                scrubPositionMs = scrubState.positionMs
                positionMs = scrubState.positionMs

                interactionListener?.onScrubStart(preScrubPositionMs)
                interactionListener?.onScrubPreview(scrubState.positionMs, currentEffectiveDurationMs())
                rebuildTimeline(positionOverrideMs = scrubState.positionMs)
                showOrUpdateTooltip(event.x, scrubState)
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!isScrubbing) return false
                val density = resources.displayMetrics.density.coerceAtLeast(1f)
                val upwardDp = (downY - event.y) / density

                if (hasTransferredToZoom) {
                    interactionListener?.onZoomDragMove(event.rawX, upwardDp)
                    return true
                }

                if (!isDraggingHorizontal && kotlin.math.abs(event.x - downX) > touchSlop) {
                    isDraggingHorizontal = true
                }

                val fraction = xToFraction(event.x)
                val scrubState = evaluateScrub(fraction, previousHighlight = lastScrubHighlight)
                lastScrubHighlight = scrubState.activeHighlight
                scrubPositionMs = scrubState.positionMs
                positionMs = scrubState.positionMs

                if (controller.isLongFormAudio(currentEffectiveDurationMs(), longAudioThresholdMs) &&
                    upwardDp >= HighlightTimelineController.ZOOM_ENTRY_UPWARD_DP &&
                    triggerZoomTransfer(event.rawX, upwardDp)
                ) {
                    rebuildTimeline(positionOverrideMs = scrubState.positionMs)
                    invalidate()
                    return true
                }

                if (scrubState.shouldTriggerHaptic) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }

                rebuildTimeline(positionOverrideMs = scrubState.positionMs)
                showOrUpdateTooltip(event.x, scrubState)
                interactionListener?.onScrubPreview(scrubState.positionMs, currentEffectiveDurationMs())
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP -> {
                dismissTooltip()
                if (!isScrubbing) return false
                isScrubbing = false
                lastScrubHighlight = null

                if (hasTransferredToZoom) {
                    hasTransferredToZoom = false
                    isDraggingHorizontal = false
                    interactionListener?.onZoomDragEnd()
                } else {
                    if (!isDraggingHorizontal) {
                        performClick()
                    }
                    isDraggingHorizontal = false
                    positionMs = scrubPositionMs
                    rebuildTimeline()
                    invalidate()
                    interactionListener?.onScrubEnd(scrubPositionMs)
                }
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                if (!isScrubbing) {
                    dismissTooltip()
                    return false
                }
                cancelActiveScrub()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }

    private fun triggerZoomTransfer(rawX: Float, upwardDp: Float): Boolean {
        if (hasTransferredToZoom) return true
        val opened = interactionListener?.onRequestZoomStrip(
            centerMs = scrubPositionMs,
            preScrubPositionMs = preScrubPositionMs,
            initialRawX = rawX,
            upwardDp = upwardDp
        ) == true
        if (!opened) return false
        hasTransferredToZoom = true
        dismissTooltip()
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        return true
    }

    private fun evaluateScrub(
        fraction: Double,
        previousHighlight: HighlightSegment?
    ): HighlightTimelineController.ScrubState {
        val effectiveDuration = currentEffectiveDurationMs()
        val highlights = (audioProfileState as? AudioProfileState.Ready)?.highlights.orEmpty()
        return controller.updateScrubState(
            fraction = fraction,
            durationMs = effectiveDuration,
            highlights = highlights,
            previousHighlight = previousHighlight,
            longAudioThresholdMs = longAudioThresholdMs,
            highlightLabelFormatter = { index ->
                context.getString(R.string.highlight_segment_label, index)
            }
        )
    }

    private fun xToFraction(x: Float): Double {
        val usableWidth = (width - paddingStart - paddingEnd).coerceAtLeast(1)
        return ((x - paddingStart) / usableWidth.toFloat()).toDouble().coerceIn(0.0, 1.0)
    }

    private fun currentEffectiveDurationMs(): Long =
        resolveEffectiveDurationMs(durationMs, audioProfileState)

    private fun currentEffectivePositionMs(): Long {
        val dur = currentEffectiveDurationMs()
        return if (dur > 0L) positionMs.coerceIn(0L, dur) else 0L
    }

    private fun rebuildTimeline(positionOverrideMs: Long = currentEffectivePositionMs()) {
        val effectiveDuration = currentEffectiveDurationMs()
        val ready = audioProfileState as? AudioProfileState.Ready
        val profile: EnergyProfile? = ready?.profile
        val highlights: List<HighlightSegment> = ready?.highlights.orEmpty()
        timelineModel = controller.buildTimeline(
            durationMs = effectiveDuration,
            positionMs = positionOverrideMs,
            profile = profile,
            highlights = highlights,
            barCount = barCount,
            longAudioThresholdMs = longAudioThresholdMs
        )
    }

    private fun updateLoadingAnimation() {
        if (audioProfileState is AudioProfileState.Loading && isAttachedToWindow) {
            if (loadingAnimator == null) {
                loadingAnimator = ValueAnimator.ofFloat(0.45f, 1.0f).apply {
                    duration = LOADING_PULSE_DURATION_MS
                    repeatMode = ValueAnimator.REVERSE
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = LinearInterpolator()
                    addUpdateListener { anim ->
                        placeholderAlphaScale = anim.animatedValue as Float
                        postInvalidateOnAnimation()
                    }
                    start()
                }
            }
        } else {
            stopLoadingAnimation()
            placeholderAlphaScale = 1f
        }
    }

    private fun stopLoadingAnimation() {
        loadingAnimator?.cancel()
        loadingAnimator = null
    }

    private fun showOrUpdateTooltip(touchX: Float, scrubState: HighlightTimelineController.ScrubState) {
        if (!isAttachedToWindow || windowToken == null) return

        val popup = ensureTooltipPopup()
        val label = tooltipTextView ?: return

        if (scrubState.activeHighlight != null) {
            val timestamp = controller.formatDuration(scrubState.positionMs)
            val highlightText = context.getString(R.string.highlight_segment_label, scrubState.activeHighlight.index)
            val builder = SpannableStringBuilder(timestamp)
            val separatorStart = builder.length
            builder.append(" · ").append(highlightText)
            builder.setSpan(
                ForegroundColorSpan(palette.highlightAccentColor),
                separatorStart + 3,
                builder.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            label.text = builder
        } else {
            label.text = scrubState.tooltipText
        }

        val measureSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        label.measure(measureSpec, measureSpec)
        val pillWidth = label.measuredWidth
        val pillHeight = label.measuredHeight

        getLocationInWindow(anchorLocation)
        val screenWidth = resources.displayMetrics.widthPixels
        val sideMargin = TOOLTIP_SCREEN_MARGIN_DP.dp(context)
        val clampedTouchX = touchX.coerceIn(paddingStart.toFloat(), (width - paddingEnd).toFloat())
        val rawLeft = (anchorLocation[0] + clampedTouchX - pillWidth * 0.5f).toInt()
        val x = rawLeft.coerceIn(sideMargin, (screenWidth - pillWidth - sideMargin).coerceAtLeast(sideMargin))
        val y = (anchorLocation[1] - pillHeight - TOOLTIP_VERTICAL_GAP_DP.dp(context)).coerceAtLeast(sideMargin)

        if (popup.isShowing) {
            popup.update(x, y, pillWidth, pillHeight)
        } else {
            popup.width = pillWidth
            popup.height = pillHeight
            popup.showAtLocation(this, Gravity.NO_GRAVITY, x, y)
        }
    }

    private fun ensureTooltipPopup(): PopupWindow {
        tooltipPopup?.let { return it }

        val textView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            paint.isFakeBoldText = true
            fontFeatureSettings = "tnum"
            maxLines = 1
            val hPad = 10.dp(context)
            val vPad = 5.dp(context)
            setPadding(hPad, vPad, hPad, vPad)
            elevation = 4.dp(context).toFloat()
        }
        tooltipTextView = textView
        updateTooltipAppearance()

        return PopupWindow(
            textView,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            false
        ).apply {
            isTouchable = false
            isFocusable = false
            isOutsideTouchable = false
            tooltipPopup = this
        }
    }

    private fun updateTooltipAppearance() {
        val textView = tooltipTextView ?: return
        textView.setTextColor(palette.onSurfaceColor)
        textView.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(palette.surfaceContainerColor)
            setStroke(
                1.dp(context),
                WaveformColorResolver.withAlpha(palette.onSurfaceColor, 0.16f)
            )
        }
    }

    private fun dismissTooltip() {
        tooltipPopup?.let {
            if (it.isShowing) {
                it.dismiss()
            }
        }
    }

    companion object {
        private const val PREFERRED_HEIGHT_DP = 38
        private const val BAR_WIDTH_DP = 2.8f
        private const val MIN_GAP_DP = 2.2f
        private const val MIN_DOT_HEIGHT_DP = 3f
        private const val MAX_BAR_HEIGHT_DP = 28f
        private const val HIGHLIGHT_CAP_BONUS_DP = 1f
        private const val LOADING_PULSE_DURATION_MS = 850L
        private const val TOOLTIP_SCREEN_MARGIN_DP = 12
        private const val TOOLTIP_VERTICAL_GAP_DP = 10
        private const val MIN_BAR_COUNT = 36
        private const val DEFAULT_BAR_COUNT = 60
        private const val MAX_BAR_COUNT = 72
    }
}
