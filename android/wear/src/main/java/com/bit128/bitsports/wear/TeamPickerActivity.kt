package com.bit128.bitsports.wear

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.wear.tiles.TileService

/** Pick the team the tile follows: a plain scrolling list, nothing to load. */
class TeamPickerActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (resources.displayMetrics.density * 24).toInt()
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad * 2) }
        fun row(text: String, size: Float, color: Int) = TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color); gravity = Gravity.CENTER
            setPadding(0, pad / 3, 0, pad / 3)
        }
        list.addView(row("YOUR TEAM", 14f, Color.GRAY))
        val current = WearPrefs.team(this)
        WearScore.TEAMS.forEach { t ->
            list.addView(row(if (t == current) "✓ $t" else t, 18f, if (t == current) Color.WHITE else Color.LTGRAY).apply {
                setOnClickListener {
                    WearPrefs.setTeam(this@TeamPickerActivity, t)
                    TileService.getUpdater(this@TeamPickerActivity).requestUpdate(ScoreTileService::class.java)
                    finish()
                }
            })
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.BLACK); addView(list) })
    }
}
