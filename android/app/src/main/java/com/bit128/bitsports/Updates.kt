package com.bit128.bitsports

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * "Is there a newer bitsports?" Every new versionName that CI builds is published as a GitHub
 * release ("v0.18.0", APK attached, family-signed); this compares its tag with this build's
 * versionName. Tapping the bar downloads the APK, and Android installs it over this one.
 */
data class AppUpdate(val version: String, val apkUrl: String?, val pageUrl: String)

object Updates {
    private const val LATEST = "https://api.github.com/repos/Hootywhooo86/bitsports/releases/latest"

    /** "0.18.0" > "0.17.2"; anything after a "-" is ignored. */
    internal fun newer(a: String, b: String): Boolean {
        fun parts(v: String) = v.removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val x = parts(a); val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }

    suspend fun check(): AppUpdate? = withContext(Dispatchers.IO) {
        try {
            val conn = URL(LATEST).openConnection() as HttpURLConnection
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            if (conn.responseCode != 200) return@withContext null
            val r = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val tag = r.optString("tag_name")
            if (!newer(tag, BuildConfig.VERSION_NAME)) return@withContext null
            val assets = r.optJSONArray("assets")
            var apk: String? = null
            if (assets != null) for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name").endsWith(".apk")) apk = a.optString("browser_download_url")
            }
            AppUpdate(tag.removePrefix("v"), apk, r.optString("html_url"))
        } catch (e: Exception) {
            null
        }
    }
}

/** A thin bar at the top when a newer bitsports is out: tap to download, × to hide it until next launch. */
@Composable
fun UpdateBanner(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var update by remember { mutableStateOf<AppUpdate?>(null) }
    LaunchedEffect(Unit) { update = Updates.check() }
    val u = update ?: return
    Row(
        modifier
            .fillMaxWidth()
            .background(Color(LocalUi.current.accent))
            .clickable { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u.apkUrl ?: u.pageUrl))) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("bitsports ${u.version} is out · tap to download", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text("×", color = Color.Black, fontSize = 18.sp, modifier = Modifier.clickable { update = null }.padding(start = 12.dp))
    }
}
