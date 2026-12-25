package com.bit128.bitsports.log

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/** The game log on disk: local-first, like your teams. */
class LogStore(context: Context) {
    private val prefs = context.getSharedPreferences("bitsports.log", Context.MODE_PRIVATE)

    fun load(): List<LoggedGame> = LogJson.decode(prefs.getString("games", null) ?: "[]")
    fun save(games: List<LoggedGame>) { prefs.edit().putString("games", LogJson.encode(games)).apply() }
}

object LogJson {
    fun encode(games: List<LoggedGame>): String = JSONArray().apply { games.forEach { put(game(it)) } }.toString()

    fun decode(json: String): List<LoggedGame> {
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i -> runCatching { game(arr.getJSONObject(i)) }.getOrNull() }
    }

    private fun game(g: LoggedGame) = JSONObject()
        .put("key", g.key).put("league", g.league).put("start", g.start.toEpochMilli())
        .put("away", side(g.away)).put("home", side(g.home)).putOpt("ending", g.ending).putOpt("venue", g.venue)
        .put("neutral", g.neutral).put("how", g.how.name).putOpt("rooting", g.rooting).put("note", g.note)

    private fun side(s: LogSide) = JSONObject().put("abbrev", s.abbrev).put("name", s.name)
        .putOpt("score", s.score).putOpt("color", s.color).putOpt("altColor", s.altColor)

    private fun game(o: JSONObject) = LoggedGame(
        key = o.getString("key"), league = o.getString("league"), start = Instant.ofEpochMilli(o.getLong("start")),
        away = side(o.getJSONObject("away")), home = side(o.getJSONObject("home")),
        ending = o.text("ending"), venue = o.text("venue"), neutral = o.optBoolean("neutral"),
        how = runCatching { How.valueOf(o.optString("how")) }.getOrDefault(How.THERE),
        rooting = o.text("rooting"), note = o.optString("note"),
    )

    private fun side(o: JSONObject) = LogSide(
        o.getString("abbrev"), o.getString("name"),
        score = if (o.has("score")) o.getInt("score") else null,
        color = if (o.has("color")) o.getLong("color") else null,
        altColor = if (o.has("altColor")) o.getLong("altColor") else null,
    )

    private fun JSONObject.text(k: String) = if (has(k)) getString(k) else null
}
