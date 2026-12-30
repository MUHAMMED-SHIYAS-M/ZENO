package com.zeno.assistant.core.dashboard

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class NewsHeadline(
    val title: String,
    val source: String = "",
    val link: String = ""
)

/**
 * Fetches live top news headlines via Google News RSS (free, no API key required).
 */
class NewsProvider {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val itemRegex = Regex("<item>(.*?)</item>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val titleRegex = Regex("<title>(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?\\s*</title>", RegexOption.DOT_MATCHES_ALL)
    private val linkRegex = Regex("<link>(.*?)</link>", RegexOption.DOT_MATCHES_ALL)
    private val sourceRegex = Regex("<source[^>]*>(.*?)</source>", RegexOption.DOT_MATCHES_ALL)

    suspend fun fetchHeadlines(limit: Int = 5): Result<List<NewsHeadline>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://news.google.com/rss?hl=en-IN&gl=IN&ceid=IN:en")
                .header("User-Agent", "Mozilla/5.0 ZENO-Android")
                .build()

            val xml = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("News feed returned HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }

            itemRegex.findAll(xml)
                .take(limit)
                .mapNotNull { m ->
                    val block = m.groupValues[1]
                    val rawTitle = titleRegex.find(block)?.groupValues?.get(1)?.let(::unescapeXml)?.trim().orEmpty()
                    if (rawTitle.isEmpty()) return@mapNotNull null
                    val source = sourceRegex.find(block)?.groupValues?.get(1)?.let(::unescapeXml)?.trim()
                        ?: rawTitle.substringAfterLast(" - ", "")
                    val cleanTitle = rawTitle.substringBeforeLast(" - ").trim().ifBlank { rawTitle }
                    val link = linkRegex.find(block)?.groupValues?.get(1)?.trim().orEmpty()
                    NewsHeadline(title = cleanTitle, source = source, link = link)
                }
                .toList()
        }
    }

    private fun unescapeXml(input: String): String = input
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
}
