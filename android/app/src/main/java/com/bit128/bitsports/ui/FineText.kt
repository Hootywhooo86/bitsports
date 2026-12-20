package com.bit128.bitsports.ui

/** Writes [s] in [FineFont] into [g] at font pixels of [u], pen at [x], baseline at [baseline]. */
fun FineFont.drawInto(g: LedGrid, s: String, x: Int, baseline: Int, u: Int, argb: Int) {
    g.shape()
    var pen = x
    for (ch in s) {
        val gl = glyph(ch)
        if (gl == null) { pen += SPACE * u; continue }
        gl.rows.forEachIndexed { row, line ->
            line.forEachIndexed { col, c ->
                if (c == '#') for (dy in 0 until u) for (dx in 0 until u) g.put(pen + (gl.left + col) * u + dx, baseline - (gl.top - row) * u + dy, argb)
            }
        }
        pen += gl.advance * u
    }
}
