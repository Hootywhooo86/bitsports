package com.bit128.bitsports.wear

import android.content.Context

/** The team picked on the watch. */
object WearPrefs {
    private fun prefs(c: Context) = c.getSharedPreferences("bitsports.wear", Context.MODE_PRIVATE)
    fun team(c: Context): String = prefs(c).getString("team", null) ?: "EDM"
    fun setTeam(c: Context, team: String) = prefs(c).edit().putString("team", team).apply()
}
