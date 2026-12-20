package com.bit128.bitsports.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** The full-screen final-horn moment: wipe, three stars, shutout padlock, the Cup. Tap to dismiss. */
@Composable
fun FinalMoment(info: FinalMoments.Info, onDone: () -> Unit) {
    val still = rememberReducedMotion()
    val feel = rememberFeel()
    val total = FinalMoments.frames(info)
    // The final buzzer sounds as the wipe starts.
    LaunchedEffect(info) { feel.buzzer() }
    val frame = if (still) total - 1 else rememberPixelFrame(PixelClock.STEP, limit = total - 1, keys = arrayOf(info))
    LaunchedEffect(info, frame >= total - 1) {
        if (frame >= total - 1) { pixelWait(2_500); onDone() }
    }
    val grid = remember(info, frame) { FinalMoments.build(info, frame) }
    Box(Modifier.fillMaxSize().background(Color.Black).clickable(onClick = onDone).padding(16.dp), contentAlignment = Alignment.Center) {
        LedBoard(grid)
    }
}
