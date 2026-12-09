package com.mardous.booming.core.model.audioprofile

import android.content.SharedPreferences
import com.mardous.booming.util.HIGHLIGHT_DETECTION_MODE
import com.mardous.booming.util.LONG_AUDIO_THRESHOLD_MINUTES
import com.mardous.booming.util.Preferences
import com.mardous.booming.util.SEEK_BAR_STYLE
import com.mardous.booming.util.SQUIGGLY_SEEK_BAR
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module

class SeekBarStylePreferenceTest {

    @Before
    fun resetPreferences() {
        sharedDelegate.delegate = InMemorySharedPreferences()
    }

    @Test
    fun `unset seek_bar_style migrates legacy squiggly_seek_bar true to Squiggly`() {
        val prefs = InMemorySharedPreferences().apply {
            edit().putBoolean(SQUIGGLY_SEEK_BAR, true).apply()
        }

        val resolved = SeekBarStyle.resolve(prefs)

        assertEquals(SeekBarStyle.Squiggly, resolved)
    }

    @Test
    fun `unset seek_bar_style defaults to Standard when legacy squiggly_seek_bar is false or absent`() {
        val emptyPrefs = InMemorySharedPreferences()
        val falsePrefs = InMemorySharedPreferences().apply {
            edit().putBoolean(SQUIGGLY_SEEK_BAR, false).apply()
        }

        assertEquals(SeekBarStyle.Standard, SeekBarStyle.resolve(emptyPrefs))
        assertEquals(SeekBarStyle.Standard, SeekBarStyle.resolve(falsePrefs))
    }

    @Test
    fun `explicit seek_bar_style overrides legacy squiggly_seek_bar`() {
        val prefs = InMemorySharedPreferences().apply {
            edit()
                .putBoolean(SQUIGGLY_SEEK_BAR, true)
                .putString(SEEK_BAR_STYLE, "standard")
                .apply()
        }
        assertEquals(SeekBarStyle.Standard, SeekBarStyle.resolve(prefs))

        prefs.edit().putString(SEEK_BAR_STYLE, "waveform").apply()
        assertEquals(SeekBarStyle.Waveform, SeekBarStyle.resolve(prefs))
    }

    @Test
    fun `Preferences delegates squigglySeekBar so Waveform keeps MiniPlayer linear`() {
        sharedDelegate.edit().putBoolean(SQUIGGLY_SEEK_BAR, true).apply()

        assertEquals(SeekBarStyle.Squiggly, Preferences.seekBarStyle)
        assertTrue(Preferences.squigglySeekBar)

        Preferences.seekBarStyle = SeekBarStyle.Waveform
        assertEquals(SeekBarStyle.Waveform, Preferences.seekBarStyle)
        assertFalse(Preferences.squigglySeekBar)

        Preferences.seekBarStyle = SeekBarStyle.Standard
        assertEquals(SeekBarStyle.Standard, Preferences.seekBarStyle)
        assertFalse(Preferences.squigglySeekBar)
    }

    @Test
    fun `Preferences reads longAudioThresholdMinutes and highlightDetectionMode with defaults`() {
        assertEquals(15, Preferences.longAudioThresholdMinutes)
        assertEquals(HighlightDetectionMode.AsmrBinaural, Preferences.highlightDetectionMode)

        sharedDelegate.edit()
            .putString(LONG_AUDIO_THRESHOLD_MINUTES, "30")
            .putString(HIGHLIGHT_DETECTION_MODE, HighlightDetectionMode.GeneralLoudness.preferenceValue)
            .apply()

        assertEquals(30, Preferences.longAudioThresholdMinutes)
        assertEquals(HighlightDetectionMode.GeneralLoudness, Preferences.highlightDetectionMode)
    }

    private class DelegatingSharedPreferences(
        var delegate: SharedPreferences
    ) : SharedPreferences {
        override fun getAll(): MutableMap<String, *> = delegate.all
        override fun getString(key: String?, defValue: String?): String? = delegate.getString(key, defValue)
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            delegate.getStringSet(key, defValues)
        override fun getInt(key: String?, defValue: Int): Int = delegate.getInt(key, defValue)
        override fun getLong(key: String?, defValue: Long): Long = delegate.getLong(key, defValue)
        override fun getFloat(key: String?, defValue: Float): Float = delegate.getFloat(key, defValue)
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = delegate.getBoolean(key, defValue)
        override fun contains(key: String?): Boolean = delegate.contains(key)
        override fun edit(): SharedPreferences.Editor = delegate.edit()
        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = delegate.registerOnSharedPreferenceChangeListener(listener)
        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = delegate.unregisterOnSharedPreferenceChangeListener(listener)
    }

    companion object {
        private val sharedDelegate = DelegatingSharedPreferences(InMemorySharedPreferences())

        @JvmStatic
        @BeforeClass
        fun setUpKoin() {
            stopKoin()
            startKoin {
                modules(module {
                    single<SharedPreferences> { sharedDelegate }
                })
            }
        }

        @JvmStatic
        @AfterClass
        fun tearDownKoin() {
            stopKoin()
        }
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val values = linkedMapOf<String, Any?>()
        private val listeners = linkedSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()

        override fun getAll(): MutableMap<String, *> = values.toMutableMap()

        override fun getString(key: String?, defValue: String?): String? =
            (values[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (values[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int =
            (values[key] as? Int) ?: defValue

        override fun getLong(key: String?, defValue: Long): Long =
            (values[key] as? Long) ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            (values[key] as? Float) ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (values[key] as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = values.containsKey(key)

        override fun edit(): SharedPreferences.Editor = Editor()

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) {
            if (listener != null) listeners.add(listener)
        }

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) {
            if (listener != null) listeners.remove(listener)
        }

        private inner class Editor : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = values?.toSet()
            }

            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = null
            }

            override fun clear(): SharedPreferences.Editor = apply {
                clearAll = true
            }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                val changedKeys = mutableListOf<String>()
                if (clearAll) {
                    changedKeys.addAll(values.keys)
                    values.clear()
                }
                for ((key, value) in pending) {
                    if (value == null) {
                        values.remove(key)
                    } else {
                        values[key] = value
                    }
                    changedKeys.add(key)
                }
                pending.clear()
                clearAll = false
                for (key in changedKeys.distinct()) {
                    listeners.forEach { it.onSharedPreferenceChanged(this@InMemorySharedPreferences, key) }
                }
            }
        }
    }
}
