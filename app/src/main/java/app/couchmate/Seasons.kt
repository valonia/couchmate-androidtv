package app.couchmate

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Seasonal menu logos (a Christmas hat, Easter eggs, a pumpkin …), chosen by date from a small list on GitHub Pages
 * (docs/seasons/seasons.json in this repo), so new ones can be added without an app update. The list is kept on the
 * device, so the logo still shows offline; outside every season – or if the list was never fetched – the menu keeps
 * the built-in logo.
 */
object Seasons {
    const val LIST_URL = "https://valonia.github.io/couchmate-androidtv/seasons/seasons.json"
    private const val REFRESH_MS = 6 * 60 * 60 * 1000L

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    @Volatile private var fetchedAt = 0L

    /** The picture for today's season, or null for the normal logo. Fetches the list at most every 6 hours. */
    suspend fun logoUrl(context: Context): String? = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences("seasons", Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - fetchedAt > REFRESH_MS) {
            val body = runCatching {
                http.newCall(Request.Builder().url(LIST_URL).build()).execute().use { r ->
                    if (r.isSuccessful) r.body?.string() else null
                }
            }.getOrNull()
            if (body != null && runCatching { JSONObject(body) }.isSuccess) {
                prefs.edit().putString("list", body).apply()
                fetchedAt = System.currentTimeMillis()
            }
        }
        prefs.getString("list", null)?.let { runCatching { pick(it, Calendar.getInstance()) }.getOrNull() }
    }

    /**
     * The first season whose dates include [today]. Dates are "MM-DD" (every year; a range may run over New Year)
     * or "YYYY-MM-DD" (holidays that move, like Easter).
     */
    fun pick(list: String, today: Calendar): String? {
        val md = String.format(Locale.ROOT, "%02d-%02d", today.get(Calendar.MONTH) + 1, today.get(Calendar.DAY_OF_MONTH))
        val ymd = String.format(Locale.ROOT, "%04d-%s", today.get(Calendar.YEAR), md)
        val seasons = JSONObject(list).optJSONArray("seasons") ?: return null
        for (i in 0 until seasons.length()) {
            val s = seasons.optJSONObject(i) ?: continue
            val dates = s.optJSONArray("dates") ?: continue
            for (j in 0 until dates.length()) {
                val range = dates.optJSONArray(j) ?: continue
                val from = range.optString(0)
                val to = range.optString(1)
                val hit = when {
                    from.length == 10 -> ymd in from..to
                    from <= to -> md in from..to
                    else -> md >= from || md <= to
                }
                if (hit) {
                    val image = s.optString("image").ifEmpty { return null }
                    return java.net.URL(java.net.URL(LIST_URL), image).toString()
                }
            }
        }
        return null
    }
}
