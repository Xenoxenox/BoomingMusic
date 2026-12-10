package com.mardous.booming.ui.component.views

import android.content.Context
import android.graphics.Color
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout
import androidx.annotation.ColorInt
import com.mardous.booming.core.model.audioprofile.AudioProfileState
import com.mardous.booming.core.model.audioprofile.HighlightTimelineController
import com.mardous.booming.core.model.player.PlayerColorScheme
import com.mardous.booming.extensions.dp
import com.mardous.booming.extensions.resources.onSurfaceColor
import com.mardous.booming.extensions.resources.surfaceColor

/**
 * Vertical container hosted inside [MusicSlider] when [SeekBarStyle.Waveform] is active.
 * Hosts the single-row [WaveformSeekBarView] and the anchored floating [WaveformZoomPopup].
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
    }

    private val waveformSeekBar: WaveformSeekBarView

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
    private var scrubStartPositionMs: Long = 0L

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

        waveformSeekBar.setInteractionListener(object : WaveformSeekBarView.InteractionListener {
            override fun onScrubStart(positionMs: Long) {
                scrubStartPositionMs = positionMs
                listener?.onScrubStart(positionMs)
            }

            override fun onScrubPreview(positionMs: Long, durationMs: Long) {
                this@WaveformSliderContainer.positionMs = positionMs
                listener?.onScrubPreview(positionMs, durationMs)
            }

            override fun onScrubEnd(positionMs: Long) {
                this@WaveformSliderContainer.positionMs = positionMs
                listener?.onScrubEnd(positionMs)
            }

            override fun onScrubCancel(restorePositionMs: Long) {
                this@WaveformSliderContainer.positionMs = restorePositionMs
                listener?.onScrubCancel(restorePositionMs)
            }

            override fun onRequestZoomStrip(
                centerMs: Long,
                preScrubPositionMs: Long,
                initialRawX: Float,
                upwardDp: Float
            ): Boolean {
                return openZoomPopup(
                    centerMs = centerMs,
                    preScrubPositionMs = preScrubPositionMs,
                    initialRawX = initialRawX,
                    upwardDp = upwardDp
                )
            }

            override fun onZoomDragMove(rawX: Float, upwardDp: Float) {
                zoomPopup?.updateGesture(rawX, upwardDp)
            }

            override fun onZoomDragEnd() {
                if (zoomPopup?.endGesture() != true) {
                    listener?.onScrubEnd(effectivePositionMs())
                }
            }

            override fun onZoomDragCancel() {
                if (zoomPopup?.cancelGesture() != true) {
                    val dur = effectiveDurationMs()
                    val restoreMs = if (dur > 0L) scrubStartPositionMs.coerceIn(0L, dur) else 0L
                    this@WaveformSliderContainer.positionMs = restoreMs
                    waveformSeekBar.setProgressMillis(restoreMs, dur, forceUpdateDuringScrub = true)
                    listener?.onScrubCancel(restoreMs)
                }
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
        val previousSongId = this.audioProfileState.songIdOrNull
        val nextSongId = state.songIdOrNull
        if (previousSongId != null && nextSongId != previousSongId) {
            dismissPopups()
        }
        this.audioProfileState = state
        this.longAudioThresholdMs = longAudioThresholdMs
        waveformSeekBar.setAudioProfileState(state, longAudioThresholdMs)
        syncZoomPopup()
    }

    fun setProgressMillis(positionMs: Long, durationMs: Long) {
        val safeDuration = durationMs.coerceAtLeast(0L)
        val safePosition = if (safeDuration > 0L) positionMs.coerceIn(0L, safeDuration) else 0L
        this.durationMs = safeDuration
        if (!waveformSeekBar.isActivelyScrubbing) {
            this.positionMs = safePosition
        }
        waveformSeekBar.setProgressMillis(safePosition, safeDuration)
        syncZoomPopup()
    }

    fun dismissPopups() {
        waveformSeekBar.cancelActiveScrub()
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
    }

    private fun openZoomPopup(
        centerMs: Long,
        preScrubPositionMs: Long,
        initialRawX: Float,
        upwardDp: Float
    ): Boolean {
        if (!isAttachedToWindow || windowToken == null) return false
        val anchor = zoomAnchorView ?: this
        val popup = zoomPopup ?: WaveformZoomPopup(context, object : WaveformZoomPopup.Listener {
            override fun onZoomScrubPreview(positionMs: Long, durationMs: Long) {
                this@WaveformSliderContainer.positionMs = positionMs
                waveformSeekBar.setProgressMillis(positionMs, effectiveDurationMs(), forceUpdateDuringScrub = true)
                listener?.onScrubPreview(positionMs, durationMs)
            }

            override fun onZoomScrubEnd(positionMs: Long) {
                this@WaveformSliderContainer.positionMs = positionMs
                waveformSeekBar.setProgressMillis(positionMs, effectiveDurationMs(), forceUpdateDuringScrub = true)
                listener?.onScrubEnd(positionMs)
            }

            override fun onZoomScrubCancel(restorePositionMs: Long) {
                this@WaveformSliderContainer.positionMs = restorePositionMs
                waveformSeekBar.setProgressMillis(restorePositionMs, effectiveDurationMs(), forceUpdateDuringScrub = true)
                listener?.onScrubCancel(restorePositionMs)
            }
        }).also { zoomPopup = it }

        return popup.showAndBeginGesture(
            anchor = anchor,
            palette = palette,
            audioProfileState = audioProfileState,
            durationMs = effectiveDurationMs(),
            longAudioThresholdMs = longAudioThresholdMs,
            centerMs = centerMs,
            preScrubPositionMs = preScrubPositionMs,
            initialRawX = initialRawX,
            upwardDp = upwardDp
        )
    }

    private fun syncZoomPopup() {
        val popup = zoomPopup ?: return
        if (!popup.isShowing) return
        popup.updateState(
            palette = palette,
            audioProfileState = audioProfileState,
            durationMs = effectiveDurationMs(),
            longAudioThresholdMs = longAudioThresholdMs
        )
    }

    private fun effectiveDurationMs(): Long =
        resolveEffectiveDurationMs(durationMs, audioProfileState)

    private fun effectivePositionMs(): Long {
        val dur = effectiveDurationMs()
        return if (dur > 0L) positionMs.coerceIn(0L, dur) else 0L
    }
}
