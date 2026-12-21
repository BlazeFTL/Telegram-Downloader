package com.blazeftl.tgdownloader

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow

object Prefs {
    private lateinit var sp: SharedPreferences

    /** UI scale (1.0 = system density). Observed by the activity. */
    val uiScale = MutableStateFlow(1f)

    fun init(c: Context) {
        sp = c.getSharedPreferences("tgdownloader", Context.MODE_PRIVATE)
        uiScale.value = sp.getFloat("ui_scale", 1f).coerceIn(0.6f, 1.4f)
    }

    var apiId: Int
        get() = sp.getInt("api_id", 0)
        set(v) {
            sp.edit().putInt("api_id", v).apply()
        }

    var apiHash: String
        get() = sp.getString("api_hash", "") ?: ""
        set(v) {
            sp.edit().putString("api_hash", v).apply()
        }

    var maxParallel: Int
        get() = sp.getInt("max_parallel", 4)
        set(v) {
            sp.edit().putInt("max_parallel", v).apply()
        }

    var jobs: String
        get() = sp.getString("jobs", "[]") ?: "[]"
        set(v) {
            sp.edit().putString("jobs", v).apply()
        }

    var autoSync: Boolean
        get() = sp.getBoolean("auto_sync", true)
        set(v) {
            sp.edit().putBoolean("auto_sync", v).apply()
        }

    var sortMode: String
        get() = sp.getString("sort_mode", "NEWEST") ?: "NEWEST"
        set(v) {
            sp.edit().putString("sort_mode", v).apply()
        }

    /** Absolute folder path for finished downloads. Empty = Download/TG Downloader. */
    var downloadDir: String
        get() = sp.getString("download_dir", "") ?: ""
        set(v) {
            sp.edit().putString("download_dir", v).apply()
        }

    var askedAllFiles: Boolean
        get() = sp.getBoolean("asked_all_files", false)
        set(v) {
            sp.edit().putBoolean("asked_all_files", v).apply()
        }

    fun int(k: String, d: Int) = sp.getInt(k, d)
    fun put(k: String, v: Int) = sp.edit().putInt(k, v).apply()

    fun setUiScale(v: Float) {
        val s = v.coerceIn(0.6f, 1.4f)
        sp.edit().putFloat("ui_scale", s).apply()
        uiScale.value = s
    }
}
