package com.bit128.bitsports

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/**
 * "Is there a newer bitsports?" Every push builds an APK and publishes it as a GitHub
 * release tagged "v0.1.0-buildN" (.github/workflows/android.yml); this compares N with
 * this build's versionCode. Same scheme as 128bitPlay's Check for updates.
 */
data class AppUpdate(val build: Int, val name: String, val apkUrl: String?, val pageUrl: String)

object Updates {
    private val BUILD_TAG = Regex("build(\\d+)")

    suspend fun check(): AppUpdate? = withContext(Dispatchers.IO) {
        try {
            val conn = URL("https://api.github.com/repos/${BuildConfig.RELEASES_REPO}/releases?per_page=5")
                .openConnection() as HttpURLConnection
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            if (conn.responseCode != 200) return@withContext null
            val arr = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
            var best: AppUpdate? = null
            for (i in 0 until arr.length()) {
                val r = arr.getJSONObject(i)
                if (r.optBoolean("draft")) continue
                val build = BUILD_TAG.find(r.optString("tag_name"))?.groupValues?.get(1)?.toIntOrNull() ?: continue
                if (best != null && build <= best.build) continue
                val assets = r.optJSONArray("assets") ?: JSONArray()
                var apk: String? = null
                for (j in 0 until assets.length()) {
                    val a = assets.getJSONObject(j)
                    if (a.optString("name").endsWith(".apk")) apk = a.optString("browser_download_url")
                }
                best = AppUpdate(build, r.optString("name"), apk, r.optString("html_url"))
            }
            best?.takeIf { it.build > BuildConfig.VERSION_CODE }
        } catch (e: Exception) {
            null
        }
    }
}
