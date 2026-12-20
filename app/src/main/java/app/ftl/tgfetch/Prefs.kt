package app.ftl.tgfetch

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    private lateinit var sp: SharedPreferences

    fun init(c: Context) {
        sp = c.getSharedPreferences("tgfetch", Context.MODE_PRIVATE)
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
        get() = sp.getInt("max_parallel", 3)
        set(v) {
            sp.edit().putInt("max_parallel", v).apply()
        }

    var jobs: String
        get() = sp.getString("jobs", "[]") ?: "[]"
        set(v) {
            sp.edit().putString("jobs", v).apply()
        }
}
