package com.mardous.booming.ui.component.views

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.core.view.isVisible
import com.mardous.booming.R
import com.mardous.booming.core.model.audioprofile.AudioProfileState
import com.mardous.booming.core.model.audioprofile.HighlightTimelineController
import com.mardous.booming.core.model.player.PlayerColorScheme
import com.mardous.booming.extensions.dp
import com.mardous.booming.extensions.resources.onSurfaceColor
import com.mardous.booming.extensions.resources.surfaceColor

/**
 * Vertical container hosted inside [MusicSlider] when [SeekBarStyle.Waveform] is active.
 * Combines [WaveformSeekBarView], a conditional `24dp` highlight jump capsule (`◀ i/N ▶` + zoom),
 * and the anchored floating [WaveformZoomPopup].
 */
class WaveformSliderContainer @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    interface Listener {
        fun onScrubStart(positionMs: Long)
        fun onScrubPreview(positionMs: Long, durationMs: Long)
        fun onScrubEnd(positionMs: Long)
        fun onScrubCancel(restorePositionMs: Long)
        fun onHighlightJump(targetMs: Long)
    }

    private val controller = HighlightTimelineController()
    private val waveformSeekBar: WaveformSeekBarView
    private val navRow: LinearLayout
    private val capsuleContainer: LinearLayout
    private val prevHighlightButton: ImageButton
    private val highlightCounterText: TextView
    private val nextHighlightButton: ImageButton
    private val zoomButton: ImageButton

    private var listener: Listener? = null
    private var zoomAnchorView: View? = null
    private var zoomPopup: WaveformZoomPopup? = null

    private var colorScheme: PlayerColorScheme = PlayerColorScheme.Unspecified
    @ColorInt
    private var tintColor: Int = Color.TRANSPARENT
    private var palette: WaveformColorPalette = resolvePalette()

    private var audioProfileState: AudioProfileState = AudioProfileState.Idle
    private var longAudioThresholdMs: Long = HighlightTimelineController.DEFAULT_LONG_AUDIO_THRESHOLD_MS
    private var durationMs: Long = 0L
    private var positionMs: Long = 0L

    @get:ColorInt
    val currentColor: Int
        get() = if (tintColor != Color.TRANSPARENT) tintColor else palette.emphasisColor

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false

        waveformSeekBar = WaveformSeekBarView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 38.dp(context))
        }
        addView(waveformSeekBar)

        navRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 24.dp(context)).apply {
                topMargin = 2.dp(context)
            }
        }

        capsuleContainer = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT)
            setPadding(4.dp(context), 0, 4.dp(context), 0)
        }

        prevHighlightButton = ImageButton(context).apply {
            setImageResource(R.drawable.ic_arrow_forward_24dp)
            rotation = 180f
            contentDescription = context.getString(R.string.previous_highlight_segment)
            background = createBorderlessRipple()
            layoutParams = LayoutParams(26.dp(context), LayoutParams.MATCH_PARENT)
            setPadding(5.dp(context), 4.dp(context), 5.dp(context), 4.dp(context))
            setOnClickListener { jumpToHighlight(next = false) }
        }

        highlightCounterText = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            paint.isFakeBoldText = true
            fontFeatureSettings = "tnum"
            gravity = Gravity.CENTER
            maxLines = 1
            background = createBorderlessRipple()
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT)
            setPadding(6.dp(context), 0, 6.dp(context), 0)
            setOnClickListener {
                openZoomPopup(centerMs = effectivePositionMs(), initialRawX = 0f, fromActiveTouch = false)
            }
        }

        nextHighlightButton = ImageButton(context).apply {
            setImageResource(R.drawable.ic_arrow_forward_24dp)
            contentDescription = context.getString(R.string.next_highlight_segment)
            background = createBorderlessRipple()
            layoutParams = LayoutParams(26.dp(context), LayoutParams.MATCH_PARENT)
            setPadding(5.dp(context), 4.dp(context), 5.dp(context), 4.dp(context))
            setOnClickListener { jumpToHighlight(next = true) }
        }

        capsuleContainer.addView(prevHighlightButton)
        capsuleContainer.addView(highlightCounterText)
        capsuleContainer.addView(nextHighlightButton)

        zoomButton = ImageButton(context).apply {
            setImageResource(R.drawable.ic_search_24dp)
            contentDescription = context.getString(R.string.open_zoom_strip)
            layoutParams = LayoutParams(28.dp(context), LayoutParams.MATCH_PARENT).apply {
                marginStart = 6.dp(context)
            }
            setPadding(6.dp(context), 4.dp(context), 6.dp(context), 4.dp(context))
            setOnClickListener {
                openZoomPopup(centerMs = effectivePositionMs(), initialRawX = 0f, fromActiveTouch = false)
            }
        }

        navRow.addView(capsuleContainer)
        navRow.addView(zoomButton)
        addView(navRow)

        waveformSeekBar.setInteractionListener(object : WaveformSeekBarView.InteractionListener {
            override fun onScrubStart(positionMs: Long) {
                listener?.onScrubStart(positionMs)
            }

            override fun onScrubPreview(positionMs: Long, durationMs: Long) {
                this@WaveformSliderContainer.positionMs = positionMs
                updateNavControls()
                listener?.onScrubPreview(positionMs, durationMs)
            }

            override fun onScrubEnd(positionMs: Long) {
                this@WaveformSliderContainer.positionMs = positionMs
                updateNavControls()
                listener?.onScrubEnd(positionMs)
            }

            override fun onScrubCancel(restorePositionMs: Long) {
                this@WaveformSliderContainer.positionMs = restorePositionMs
                updateNavControls()
                listener?.onScrubCancel(restorePositionMs)
            }

            override fun onRequestZoomStrip(centerMs: Long, initialRawX: Float, fromActiveTouch: Boolean) {
                openZoomPopup(centerMs = centerMs, initialRawX = initialRawX, fromActiveTouch = fromActiveTouch)
            }

            override fun onZoomDragMove(rawX: Float) {
                zoomPopup?.updateExternalDrag(rawX)
            }

            override fun onZoomDragEnd() {
                zoomPopup?.endExternalDrag()
            }

            override fun onZoomDragCancel() {
                zoomPopup?.cancelExternalDrag()
            }
        })

        applyPaletteToViews()
    }

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    fun setZoomAnchorView(anchor: View?) {
        this.zoomAnchorView = anchor
    }

    fun setColorScheme(scheme: PlayerColorScheme) {
        if (this.colorScheme == scheme) return
        this.colorScheme = scheme
        refreshPalette()
    }

    fun setTintColor(@ColorInt color: Int) {
        if (this.tintColor == color) return
        this.tintColor = color
        refreshPalette()
    }

    fun setAudioProfileState(
        state: AudioProfileState,
        longAudioThresholdMs: Long = HighlightTimelineController.DEFAULT_LONG_AUDIO_THRESHOLD_MS
    ) {
        this.audioProfileState = state
        this.longAudioThresholdMs = longAudioThresholdMs
        waveformSeekBar.setAudioProfileState(state, longAudioThresholdMs)
        updateNavControls()
        syncZoomPopup()
    }

    fun setProgressMillis(positionMs: Long, durationMs: Long) {
        val safeDuration = durationMs.coerceAtLeast(0L)
        val safePosition = if (safeDuration > 0L) positionMs.coerceIn(0L, safeDuration) else 0L
        this.durationMs = safeDuration
        this.positionMs = safePosition
        waveformSeekBar.setProgressMillis(safePosition, safeDuration)
        updateNavControls()
        syncZoomPopup()
    }

    fun dismissPopups() {
        zoomPopup?.dismiss()
    }

    override fun onDetachedFromWindow() {
        dismissPopups()
        super.onDetachedFromWindow()
    }

    private fun refreshPalette() {
        palette = resolvePalette()
        applyPaletteToViews()
        syncZoomPopup()
    }

    private fun resolvePalette(): WaveformColorPalette {
        return WaveformColorResolver.resolve(
            scheme = colorScheme,
            tintColor = tintColor,
            fallbackSurfaceColor = context.surfaceColor(),
            fallbackOnSurfaceColor = context.onSurfaceColor()
        )
    }

    private fun applyPaletteToViews() {
        waveformSeekBar.setColorPalette(palette)

        val pillBackground = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(WaveformColorResolver.withAlpha(palette.onSurfaceColor, 0.08f))
            setStroke(
                1.dp(context),
                WaveformColorResolver.withAlpha(palette.onSurfaceColor, 0.14f)
            )
        }
        capsuleContainer.background = pillBackground
        zoomButton.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(WaveformColorResolver.withAlpha(palette.onSurfaceColor, 0.08f))
            setStroke(
                1.dp(context),
                WaveformColorResolver.withAlpha(palette.onSurfaceColor, 0.14f)
            )
        }

        prevHighlightButton.setColorFilter(palette.onSurfaceColor)
        nextHighlightButton.setColorFilter(palette.onSurfaceColor)
        zoomButton.setColorFilter(palette.onSurfaceColor)
        updateCounterAppearance()
    }

    private fun updateNavControls() {
        val effectiveDuration = effectiveDurationMs()
        val effectivePos = effectivePositionMs()
        val highlights = (audioProfileState as? AudioProfileState.Ready)?.highlights.orEmpty()
        val visibleHighlights = controller.filterVisibleHighlights(
            durationMs = effectiveDuration,
            highlights = highlights,
            longAudioThresholdMs = longAudioThresholdMs
        )
        val showHighlightControls = controller.isLongFormAudio(effectiveDuration, longAudioThresholdMs) &&
            visibleHighlights.isNotEmpty()

        if (navRow.isVisible != showHighlightControls) {
            navRow.isVisible = showHighlightControls
        }
        if (!showHighlightControls) return

        val active = controller.findHighlightAt(effectivePos, effectiveDuration, visibleHighlights, longAudioThresholdMs)
        val activeIdx = active?.index ?: 0
        highlightCounterText.text = "$activeIdx / ${visibleHighlights.size}"
        updateCounterAppearance(hasActiveHighlight = active != null)

        val hasPrev = controller.previousHighlightTargetMs(
            positionMs = effectivePos,
            durationMs = effectiveDuration,
            highlights = visibleHighlights,
            longAudioThresholdMs = longAudioThresholdMs
        ) != null
        val hasNext = controller.nextHighlightTargetMs(
            positionMs = effectivePos,
            durationMs = effectiveDuration,
            highlights = visibleHighlights,
            longAudioThresholdMs = longAudioThresholdMs
        ) != null

        prevHighlightButton.isEnabled = hasPrev
        prevHighlightButton.alpha = if (hasPrev) 1f else 0.32f
        nextHighlightButton.isEnabled = hasNext
        nextHighlightButton.alpha = if (hasNext) 1f else 0.32f
    }

    private fun updateCounterAppearance(hasActiveHighlight: Boolean = false) {
        highlightCounterText.setTextColor(
            if (hasActiveHighlight) palette.highlightAccentColor else palette.onSurfaceColor
        )
    }

    private fun jumpToHighlight(next: Boolean) {
        val effectiveDuration = effectiveDurationMs()
        val effectivePos = effectivePositionMs()
        val highlights = (audioProfileState as? AudioProfileState.Ready)?.highlights.orEmpty()
        val targetMs = if (next) {
            controller.nextHighlightTargetMs(
                positionMs = effectivePos,
                durationMs = effectiveDuration,
                highlights = highlights,
                longAudioThresholdMs = longAudioThresholdMs
            )
        } else {
            controller.previousHighlightTargetMs(
                positionMs = effectivePos,
                durationMs = effectiveDuration,
                highlights = highlights,
                longAudioThresholdMs = longAudioThresholdMs
            )
        } ?: return

        setProgressMillis(targetMs, effectiveDuration)
        listener?.onHighlightJump(targetMs)
    }

    private fun openZoomPopup(centerMs: Long, initialRawX: Float, fromActiveTouch: Boolean) {
        if (!isAttachedToWindow || windowToken == null) return
        val anchor = zoomAnchorView ?: this
        val popup = zoomPopup ?: WaveformZoomPopup(context, object : WaveformZoomPopup.Listener {
            override fun onZoomScrubStart(positionMs: Long) {
                listener?.onScrubStart(positionMs)
            }

            override fun onZoomScrubPreview(positionMs: Long, durationMs: Long) {
                this@WaveformSliderContainer.positionMs = positionMs
                waveformSeekBar.setProgressMillis(positionMs, effectiveDurationMs(), forceUpdateDuringScrub = true)
                updateNavControls()
                listener?.onScrubPreview(positionMs, durationMs)
            }

            override fun onZoomScrubEnd(positionMs: Long) {
                this@WaveformSliderContainer.positionMs = positionMs
                waveformSeekBar.setProgressMillis(positionMs, effectiveDurationMs(), forceUpdateDuringScrub = true)
                updateNavControls()
                listener?.onScrubEnd(positionMs)
            }

            override fun onZoomScrubCancel(restorePositionMs: Long) {
                this@WaveformSliderContainer.positionMs = restorePositionMs
                waveformSeekBar.setProgressMillis(restorePositionMs, effectiveDurationMs(), forceUpdateDuringScrub = true)
                updateNavControls()
                listener?.onScrubCancel(restorePositionMs)
            }

            override fun onZoomHighlightJump(targetMs: Long) {
                setProgressMillis(targetMs, effectiveDurationMs())
                listener?.onHighlightJump(targetMs)
            }

            override fun onZoomDismissed() {}
        }).also { zoomPopup = it }

        popup.show(
            anchor = anchor,
            palette = palette,
            audioProfileState = audioProfileState,
            positionMs = effectivePositionMs(),
            durationMs = effectiveDurationMs(),
            longAudioThresholdMs = longAudioThresholdMs,
            centerMs = centerMs,
            fromActiveTouch = fromActiveTouch
        )
        if (fromActiveTouch) {
            popup.beginExternalDrag(initialRawX = initialRawX, centerMs = centerMs)
        }
    }

    private fun syncZoomPopup() {
        val popup = zoomPopup ?: return
        if (!popup.isShowing) return
        popup.updateState(
            palette = palette,
            audioProfileState = audioProfileState,
            positionMs = effectivePositionMs(),
            durationMs = effectiveDurationMs(),
            longAudioThresholdMs = longAudioThresholdMs
        )
    }

    private fun effectiveDurationMs(): Long {
        if (durationMs > 0L) return durationMs
        return (audioProfileState as? AudioProfileState.Ready)?.profile?.durationMs?.coerceAtLeast(0L) ?: 0L
    }

    private fun effectivePositionMs(): Long {
        val dur = effectiveDurationMs()
        return if (dur > 0L) positionMs.coerceIn(0L, dur) else 0L
    }

    private fun createBorderlessRipple() = context.obtainStyledAttributes(
        intArrayOf(android.R.attr.selectableItemBackgroundBorderless)
    ).let { typed ->
        val drawable = typed.getDrawable(0)
        typed.recycle()
        drawable
    }
}
