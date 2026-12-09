package com.mardous.booming.ui.component.views

import android.content.Context
import android.content.res.TypedArray
import android.graphics.Color
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.SeekBar
import androidx.core.content.withStyledAttributes
import com.google.android.material.slider.Slider
import com.mardous.booming.R
import com.mardous.booming.core.model.audioprofile.AudioProfileState
import com.mardous.booming.core.model.audioprofile.HighlightTimelineController
import com.mardous.booming.core.model.audioprofile.SeekBarStyle
import com.mardous.booming.core.model.player.PlayerColorScheme
import com.mardous.booming.extensions.resources.applyColor
import com.mardous.booming.util.Preferences

/**
 * @author Christians M.A. (mardous)
 */
class MusicSlider @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var listener: Listener? = null
    private var internalView: View? = null
    val progressView get() = internalView

    private val seekBar get() = internalView as? SeekBar
    private val slider get() = internalView as? Slider
    private val waveformContainer get() = internalView as? WaveformSliderContainer

    private var thumbHeight = -1
    private var trackHeight = -1

    var seekBarStyle: SeekBarStyle = SeekBarStyle.Standard
        private set

    private var colorScheme: PlayerColorScheme = PlayerColorScheme.Unspecified
    private var audioProfileState: AudioProfileState = AudioProfileState.Idle
    private var longAudioThresholdMs: Long = HighlightTimelineController.DEFAULT_LONG_AUDIO_THRESHOLD_MS
    private var durationMs: Long = 0L
    private var positionMs: Long = 0L
    private var lastDetachedState: ProgressViewState? = null

    var isTrackingTouch: Boolean = false
        private set

    var currentColor: Int
        set(value) {
            seekBar?.applyColor(value)
            slider?.applyColor(value)
            waveformContainer?.applyColor(value)
        }
        get() = seekBar?.progressTintList?.defaultColor
            ?: slider?.trackActiveTintList?.defaultColor
            ?: waveformContainer?.currentColor
            ?: Color.TRANSPARENT

    var animateSquigglyProgress: Boolean
        get() = (seekBar?.progressDrawable as? SquigglyProgress)?.animate == true
        set(value) {
            (seekBar?.progressDrawable as? SquigglyProgress)?.animate = value
        }

    var valueFrom: Int
        set(valueFrom) {
            seekBar?.min = valueFrom
            slider?.valueFrom = valueFrom.toFloat()
        }
        get() = seekBar?.min ?: slider?.valueFrom?.toInt() ?: 0

    var valueTo: Int
        set(valueTo) {
            durationMs = valueTo.toLong().coerceAtLeast(0L)
            seekBar?.max = valueTo
            slider?.valueTo = valueTo.toFloat().coerceAtLeast(1f)
            waveformContainer?.setProgressMillis(positionMs, durationMs)
        }
        get() = seekBar?.max
            ?: slider?.valueTo?.toInt()
            ?: durationMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

    var value: Int
        set(value) {
            positionMs = value.toLong().coerceAtLeast(0L)
            seekBar?.progress = value
            slider?.let { slider ->
                slider.value = value.toFloat().coerceIn(slider.valueFrom, slider.valueTo)
            }
            waveformContainer?.setProgressMillis(positionMs, durationMs)
        }
        get() = seekBar?.progress
            ?: slider?.value?.toInt()
            ?: positionMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

    init {
        clipChildren = false
        clipToPadding = false
        context.withStyledAttributes(attrs, R.styleable.MusicSlider) {
            thumbHeight = getDimensionPixelSize(R.styleable.MusicSlider_musicSliderThumbHeight, -1)
            trackHeight = getDimensionPixelSize(R.styleable.MusicSlider_musicSliderTrackHeight, -1)
            val initialStyle = if (hasValue(R.styleable.MusicSlider_squigglyStyle)) {
                if (getBoolean(R.styleable.MusicSlider_squigglyStyle, false)) {
                    SeekBarStyle.Squiggly
                } else {
                    SeekBarStyle.Standard
                }
            } else {
                Preferences.seekBarStyle
            }
            seekBarStyle = initialStyle
            inflateSliderView(
                style = initialStyle,
                previousState = ProgressViewState.from(this)
            )
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (internalView == null) {
            inflateSliderView(seekBarStyle, lastDetachedState)
        }
    }

    override fun onDetachedFromWindow() {
        lastDetachedState = detachInternalView()
        super.onDetachedFromWindow()
    }

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    fun setUseSquiggly(useSquiggly: Boolean) {
        setSeekBarStyle(if (useSquiggly) SeekBarStyle.Squiggly else SeekBarStyle.Standard)
    }

    fun setSeekBarStyle(style: SeekBarStyle) {
        if (style != this.seekBarStyle || internalView == null) {
            val previousState = detachInternalView()
            this.seekBarStyle = style
            inflateSliderView(style, previousState)
        }
    }

    fun setColorScheme(scheme: PlayerColorScheme) {
        this.colorScheme = scheme
        waveformContainer?.setColorScheme(scheme)
    }

    fun setAudioProfileState(
        state: AudioProfileState,
        longAudioThresholdMs: Long = Preferences.longAudioThresholdMs
    ) {
        this.audioProfileState = state
        this.longAudioThresholdMs = longAudioThresholdMs
        waveformContainer?.setAudioProfileState(state, longAudioThresholdMs)
    }

    fun setProgressMillis(positionMs: Long, durationMs: Long) {
        val safeDuration = durationMs.coerceAtLeast(0L)
        val safePosition = if (safeDuration > 0L) positionMs.coerceIn(0L, safeDuration) else 0L
        this.durationMs = safeDuration
        this.positionMs = safePosition

        val intDuration = safeDuration.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        val intPosition = safePosition.coerceIn(0L, safeDuration).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        seekBar?.max = intDuration
        seekBar?.progress = intPosition
        slider?.let {
            it.valueTo = intDuration.toFloat().coerceAtLeast(1f)
            it.value = intPosition.toFloat().coerceIn(it.valueFrom, it.valueTo)
        }
        waveformContainer?.setProgressMillis(safePosition, safeDuration)
    }

    fun dismissPopups() {
        waveformContainer?.dismissPopups()
    }

    private fun detachInternalView(): ProgressViewState {
        val state = ProgressViewState.from(this)
        isTrackingTouch = false
        waveformContainer?.dismissPopups()
        waveformContainer?.setListener(null)
        removeAllViews()
        slider?.clearOnChangeListeners()
        slider?.clearOnSliderTouchListeners()
        seekBar?.setOnSeekBarChangeListener(null)
        internalView = null
        return state
    }

    private fun inflateSliderView(style: SeekBarStyle, previousState: ProgressViewState?) {
        internalView = when (style) {
            SeekBarStyle.Standard -> LayoutInflater.from(context).inflate(R.layout.music_progress_slider, this, false)
            SeekBarStyle.Squiggly -> LayoutInflater.from(context).inflate(R.layout.music_squiggly_slider, this, false)
            SeekBarStyle.Waveform -> WaveformSliderContainer(context).apply {
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
                setZoomAnchorView(this@MusicSlider)
                setColorScheme(colorScheme)
                setAudioProfileState(audioProfileState, longAudioThresholdMs)
            }
        }
        (internalView as? Slider)?.let {
            if (thumbHeight != -1) {
                it.thumbHeight = thumbHeight
            }
            if (trackHeight != -1) {
                it.trackHeight = trackHeight
            }
        }
        if (previousState != null) {
            this.valueFrom = previousState.min
            if (previousState.durationMs > 0L) {
                setProgressMillis(previousState.positionMs, previousState.durationMs)
            } else {
                this.valueTo = previousState.max
                this.value = previousState.progress
            }
            if (previousState.currentColor != Color.TRANSPARENT) {
                this.currentColor = previousState.currentColor
            }
        } else if (durationMs > 0L) {
            setProgressMillis(positionMs, durationMs)
        }
        addView(internalView)
        setupInternalListener()
    }

    private fun setupInternalListener() {
        seekBar?.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(
                seekBar: SeekBar?,
                progress: Int,
                fromUser: Boolean
            ) {
                positionMs = progress.toLong().coerceAtLeast(0L)
                if (fromUser) {
                    (listener as? ExtendedListener)?.onPreviewMillis(this@MusicSlider, positionMs, durationMs)
                }
                listener?.onProgressChanged(this@MusicSlider, progress, fromUser)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                isTrackingTouch = true
                listener?.onStartTrackingTouch(this@MusicSlider)
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                isTrackingTouch = false
                (listener as? ExtendedListener)?.onSeekToMillis(this@MusicSlider, positionMs)
                listener?.onStopTrackingTouch(this@MusicSlider)
            }
        })
        slider?.addOnChangeListener { _, value, fromUser ->
            positionMs = value.toLong().coerceAtLeast(0L)
            if (fromUser) {
                (listener as? ExtendedListener)?.onPreviewMillis(this, positionMs, durationMs)
            }
            listener?.onProgressChanged(this, value.toInt(), fromUser)
        }
        slider?.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {
                isTrackingTouch = true
                listener?.onStartTrackingTouch(this@MusicSlider)
            }

            override fun onStopTrackingTouch(slider: Slider) {
                isTrackingTouch = false
                (listener as? ExtendedListener)?.onSeekToMillis(this@MusicSlider, positionMs)
                listener?.onStopTrackingTouch(this@MusicSlider)
            }
        })
        waveformContainer?.setListener(object : WaveformSliderContainer.Listener {
            override fun onScrubStart(positionMs: Long) {
                isTrackingTouch = true
                listener?.onStartTrackingTouch(this@MusicSlider)
            }

            override fun onScrubPreview(positionMs: Long, durationMs: Long) {
                this@MusicSlider.positionMs = positionMs
                this@MusicSlider.durationMs = durationMs
                (listener as? ExtendedListener)?.onPreviewMillis(this@MusicSlider, positionMs, durationMs)
                val intProgress = positionMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                listener?.onProgressChanged(this@MusicSlider, intProgress, true)
            }

            override fun onScrubEnd(positionMs: Long) {
                isTrackingTouch = false
                this@MusicSlider.positionMs = positionMs
                (listener as? ExtendedListener)?.onSeekToMillis(this@MusicSlider, positionMs)
                listener?.onStopTrackingTouch(this@MusicSlider)
            }

            override fun onScrubCancel(restorePositionMs: Long) {
                isTrackingTouch = false
                this@MusicSlider.positionMs = restorePositionMs
                (listener as? ExtendedListener)?.onPreviewMillis(this@MusicSlider, restorePositionMs, durationMs)
                val intProgress = restorePositionMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                listener?.onProgressChanged(this@MusicSlider, intProgress, true)
                listener?.onStopTrackingTouch(this@MusicSlider)
            }

            override fun onHighlightJump(targetMs: Long) {
                this@MusicSlider.positionMs = targetMs
                val intProgress = targetMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                val ext = listener as? ExtendedListener
                if (ext != null) {
                    ext.onHighlightJump(this@MusicSlider, targetMs)
                    ext.onProgressChanged(this@MusicSlider, intProgress, true)
                } else {
                    listener?.onProgressChanged(this@MusicSlider, intProgress, true)
                    listener?.onStopTrackingTouch(this@MusicSlider)
                }
            }
        })
    }

    interface Listener {
        fun onProgressChanged(slider: MusicSlider, progress: Int, fromUser: Boolean)
        fun onStartTrackingTouch(slider: MusicSlider)
        fun onStopTrackingTouch(slider: MusicSlider)
    }

    interface ExtendedListener : Listener {
        fun onPreviewMillis(slider: MusicSlider, positionMs: Long, durationMs: Long) {}
        fun onSeekToMillis(slider: MusicSlider, positionMs: Long) {}
        fun onHighlightJump(slider: MusicSlider, positionMs: Long) {}
    }

    private class ProgressViewState(
        val max: Int,
        val min: Int,
        val progress: Int,
        val positionMs: Long,
        val durationMs: Long,
        val currentColor: Int = Color.TRANSPARENT
    ) {
        companion object {
            fun from(slider: MusicSlider) = ProgressViewState(
                max = slider.valueTo,
                min = slider.valueFrom,
                progress = slider.value,
                positionMs = slider.positionMs,
                durationMs = slider.durationMs,
                currentColor = slider.currentColor
            )

            fun from(a: TypedArray): ProgressViewState {
                val max = a.getInt(R.styleable.MusicSlider_android_max, 100)
                val min = a.getInt(R.styleable.MusicSlider_android_min, 0)
                val progress = a.getInt(R.styleable.MusicSlider_android_progress, 0)
                return ProgressViewState(
                    max = max,
                    min = min,
                    progress = progress,
                    positionMs = progress.toLong().coerceAtLeast(0L),
                    durationMs = max.toLong().coerceAtLeast(0L)
                )
            }
        }
    }
}
