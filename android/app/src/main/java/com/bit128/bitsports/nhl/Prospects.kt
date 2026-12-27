package com.bit128.bitsports.nhl

import org.json.JSONObject
import java.time.LocalDate
import java.time.Period

/** One of a team's young players (api-web prospects/{team}). */
data class Prospect(val id: Int, val name: String, val pos: String, val shoots: String?, val heightCm: Int?, val weightKg: Int?, val born: LocalDate?, val from: String?) {
    fun age(today: LocalDate): Int? = born?.let { Period.between(it, today).years }

    companion object {
        /** Forwards, then defence, then goalies, youngest first in each. */
        fun parse(json: String): List<Prospect> {
            val o = JSONObject(json)
            return listOf("forwards", "defensemen", "goalies").flatMap { k ->
                val a = o.optJSONArray(k)
                (0 until (a?.length() ?: 0)).mapNotNull { a!!.optJSONObject(it) }.map { p ->
                    fun word(key: String) = p.optJSONObject(key)?.optString("default").orEmpty().ifBlank { null }
                    fun num(key: String) = p.optInt(key).takeIf { it > 0 }
                    Prospect(
                        id = p.optInt("id"), name = listOfNotNull(word("firstName"), word("lastName")).joinToString(" "),
                        pos = p.optString("positionCode"), shoots = p.optString("shootsCatches").ifBlank { null },
                        heightCm = num("heightInCentimeters"), weightKg = num("weightInKilograms"),
                        born = runCatching { LocalDate.parse(p.optString("birthDate")) }.getOrNull(),
                        from = listOfNotNull(word("birthCity"), p.optString("birthCountry").ifBlank { null }).joinToString(", ").ifBlank { null },
                    )
                }.sortedByDescending { it.born }
            }
        }
    }
}
