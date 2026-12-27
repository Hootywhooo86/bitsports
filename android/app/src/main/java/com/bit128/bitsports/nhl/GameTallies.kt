package com.bit128.bitsports.nhl

import kotlin.math.abs

// Sums over a game's play-by-play that the NHL doesn't add up itself: who's winning the draws and
// where, where the hits and turnovers happen, who's drawing the penalties, why play stopped, and
// who's been out there too long. All pure, so all tested.

/** Whose end of the ice: AWAY is the end the away team defends. */
enum class IceEnd { AWAY, NEUTRAL, HOME }

data class Faceoffs(
    val awayWins: Int,
    val homeWins: Int,
    /** Draws won by (away, home) in each part of the ice. */
    val zones: Map<IceEnd, Pair<Int, Int>>,
    /** Everyone who has taken a draw, busiest first. */
    val takers: List<Taker>,
    /** Head-to-head pairs, away man against home man, most-met first. */
    val duels: List<Duel>,
) {
    data class Taker(val id: Int, val name: String, val home: Boolean, val won: Int, val lost: Int) {
        val taken get() = won + lost
        val pct get() = if (taken == 0) 0 else Math.round(won * 100f / taken)
    }
    data class Duel(val away: String, val home: String, val awayWins: Int, val homeWins: Int) {
        val met get() = awayWins + homeWins
    }

    companion object {
        fun of(d: GameDetail): Faceoffs {
            val zones = IceEnd.entries.associateWith { intArrayOf(0, 0) }
            val won = HashMap<Int, Int>(); val lost = HashMap<Int, Int>(); val home = HashMap<Int, Boolean>()
            val duels = LinkedHashMap<Pair<Int, Int>, IntArray>()
            var a = 0; var h = 0
            for (p in d.plays) {
                if (p.type != "faceoff" || p.periodType == "SO") continue
                val w = p.details.optInt("winningPlayerId"); val l = p.details.optInt("losingPlayerId")
                val homeWon = p.teamId == d.game.home.id
                if (homeWon) h++ else a++
                GameTallies.end(d, p)?.let { zones.getValue(it)[if (homeWon) 1 else 0]++ }
                if (w == 0 || l == 0) continue
                won.merge(w, 1, Int::plus); lost.merge(l, 1, Int::plus)
                home[w] = homeWon; home[l] = !homeWon
                val key = if (homeWon) l to w else w to l
                duels.getOrPut(key) { intArrayOf(0, 0) }[if (homeWon) 1 else 0]++
            }
            fun name(id: Int) = d.roster[id] ?: "?"
            return Faceoffs(
                awayWins = a, homeWins = h,
                zones = zones.mapValues { it.value[0] to it.value[1] },
                takers = (won.keys + lost.keys).map { Taker(it, name(it), home[it] == true, won[it] ?: 0, lost[it] ?: 0) }
                    .sortedWith(compareByDescending<Taker> { it.taken }.thenByDescending { it.won }.thenBy { it.name }),
                duels = duels.map { (k, v) -> Duel(name(k.first), name(k.second), v[0], v[1]) }
                    .sortedWith(compareByDescending<Duel> { it.met }.thenByDescending { abs(it.awayWins - it.homeWins) }.thenBy { it.away }),
            )
        }
    }
}

/** A hit, giveaway or takeaway, turned like the shot heat map: away attacks left and home right, all game. */
data class IceMark(val home: Boolean, val x: Float, val y: Float, val player: String?, val period: Int)

data class PenaltyDrawer(val name: String, val home: Boolean, val drawn: Int, val taken: Int)

object GameTallies {
    /** Turns a play so home always defends the left-hand net, whatever end they're in this period. */
    private fun flip(p: Play) = p.homeDefends == "right"

    /** Which end a play was in. The feed's zone letter is from the point of view of the play's own team. */
    fun end(d: GameDetail, p: Play): IceEnd? {
        val home = p.teamId == d.game.home.id
        return when (p.details.optString("zoneCode")) {
            "N" -> IceEnd.NEUTRAL
            "O" -> if (home) IceEnd.AWAY else IceEnd.HOME
            "D" -> if (home) IceEnd.HOME else IceEnd.AWAY
            else -> null
        }
    }

    /** Every play of [type] ("hit", "giveaway", "takeaway") that has a spot on the ice. */
    fun marks(d: GameDetail, type: String): List<IceMark> = d.plays
        .filter { it.type == type && it.x != null && it.y != null && it.homeDefends != null }
        .map { p ->
            val s = if (flip(p)) -1f else 1f
            val who = p.details.optInt(if (type == "hit") "hittingPlayerId" else "playerId")
            IceMark(p.teamId == d.game.home.id, p.x!! * s, p.y!! * s, d.roster[who], p.period)
        }

    /** Who's earning the power plays: penalties drawn, with the ones he took alongside. */
    fun penalties(d: GameDetail): List<PenaltyDrawer> {
        val drawn = HashMap<Int, Int>(); val taken = HashMap<Int, Int>(); val home = HashMap<Int, Boolean>()
        for (p in d.plays) {
            // Fights and misconducts come with a "drawn by" too, but nobody earned a power play from them.
            if (p.type != "penalty" || p.details.optString("descKey") == "fighting" || p.details.optInt("duration") >= 10) continue
            val homeTook = p.teamId == d.game.home.id // the play belongs to the penalized team
            p.details.optInt("drawnByPlayerId").takeIf { it > 0 }?.let { drawn.merge(it, 1, Int::plus); home[it] = !homeTook }
            p.details.optInt("committedByPlayerId").takeIf { it > 0 }?.let { taken.merge(it, 1, Int::plus); home[it] = homeTook }
        }
        return drawn.map { (id, n) -> PenaltyDrawer(d.roster[id] ?: "?", home[id] == true, n, taken[id] ?: 0) }
            .sortedWith(compareByDescending<PenaltyDrawer> { it.drawn }.thenBy { it.taken }.thenBy { it.name })
    }

    /** Why play is stopped right now ("ICING"), or null while the puck's in play. */
    fun stoppedFor(d: GameDetail): String? {
        val c = d.game.clock ?: return null
        if (!d.game.state.isLive || c.inIntermission || c.running) return null
        val last = d.plays.lastOrNull { it.type != "delayed-penalty" } ?: return null
        if (last.type != "stoppage" || last.period != c.period) return null
        val why = last.details.optString("reason")
        return (if (why.isBlank()) last.details.optString("secondaryReason") else why).ifBlank { null }?.let(::stopWords)
    }

    /** Short words for the feed's stoppage codes, sized for the LED board. */
    fun stopWords(code: String): String = STOPS[code] ?: when {
        code.startsWith("chlg-") -> "CHALLENGE" + when {
            code.endsWith("off-side") -> ": OFFSIDE"
            code.endsWith("goal-interference") -> ": GOALIE"
            else -> ""
        }
        else -> code.replace('-', ' ').uppercase().take(20).trim()
    }

    private val STOPS = mapOf(
        "goalie-stopped-after-sog" to "GOALIE HOLDS ON",
        "goalie-puck-frozen-played-from-beyond-center" to "GOALIE HOLDS ON",
        "puck-in-netting" to "PUCK IN NETTING",
        "puck-in-crowd" to "PUCK IN CROWD",
        "puck-in-benches" to "PUCK IN BENCH",
        "puck-in-penalty-benches" to "PUCK IN BENCH",
        "puck-frozen" to "PUCK FROZEN",
        "skater-puck-frozen" to "PUCK FROZEN",
        "icing" to "ICING",
        "offside" to "OFFSIDE",
        "hand-pass" to "HAND PASS",
        "high-stick" to "HIGH STICK",
        "tv-timeout" to "TV TIMEOUT",
        "home-timeout" to "TIMEOUT",
        "visitor-timeout" to "TIMEOUT",
        "video-review" to "VIDEO REVIEW",
        "player-injury" to "PLAYER HURT",
        "player-equipment" to "EQUIPMENT",
        "referee-or-linesman" to "OFFICIAL'S STOP",
        "net-dislodged-defensive-skater" to "NET OFF",
        "net-dislodged-offensive-skater" to "NET OFF",
        "rink-repair" to "RINK REPAIR",
        "ice-problem" to "ICE REPAIR",
    )
}

/** Who's working hardest: the longest shifts right now (when the NHL's chart is fresh) and the most ice time. */
data class Legs(
    /** On the ice now, longest shift first; empty when the chart is too far behind to trust. */
    val now: List<Row>,
    /** Seconds the shift chart is behind the game clock, or null when nobody's playing. */
    val behind: Int?,
    /** Most ice time tonight, from the box score. */
    val most: List<Row>,
) {
    data class Row(val id: Int, val name: String, val number: Int?, val home: Boolean, val seconds: Int)

    companion object {
        /** A typical NHL shift is about 45 seconds; past a minute is a long one. */
        const val LONG = 60
        /** Past this the chart describes a moment that's gone, so shift lengths aren't shown. */
        const val FRESH = 45

        fun of(g: Game, x: GameExtras): Legs {
            val skaters = (x.away.skaters.map { it to false } + x.home.skaters.map { it to true })
            val byId = skaters.associateBy { it.first.id }
            val snap = OnIce.snapshot(g, x.shifts)
            val now = if (snap == null || snap.behind > FRESH) emptyList() else (snap.away + snap.home).mapNotNull { s ->
                val (sk, home) = byId[s.playerId] ?: return@mapNotNull null // goalies stay out all night
                Row(sk.id, sk.name, sk.number, home, snap.at - s.start)
            }.sortedByDescending { it.seconds }
            val most = skaters.mapNotNull { (sk, home) ->
                NhlExtrasParser.seconds(sk.toi)?.takeIf { it > 0 }?.let { Row(sk.id, sk.name, sk.number, home, it) }
            }.sortedByDescending { it.seconds }
            return Legs(now, snap?.behind, most)
        }
    }
}
