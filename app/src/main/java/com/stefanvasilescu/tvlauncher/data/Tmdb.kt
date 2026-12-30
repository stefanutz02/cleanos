package com.stefanvasilescu.tvlauncher.data

import com.stefanvasilescu.tvlauncher.BuildConfig
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class Title(
    val id: Int,
    val tv: Boolean,
    val name: String,
    val year: String,
    val rating: Double,
    val genres: String,
    val overview: String,
    val poster: String?,
    val backdrop: String?,
) {
    val meta: String
        get() = listOf(
            if (tv) "Series" else "Movie",
            year,
            genres,
            if (rating > 0) "★ " + String.format(Locale.US, "%.1f", rating) else "",
        ).filter { it.isNotEmpty() }.joinToString("  ·  ")
}

/** Extra facts for the details page. */
data class Extra(val tagline: String, val facts: String, val cast: String)

enum class Feed(val label: String, val path: String) {
    Explore("Explore", "all"),
    Movies("Movies", "movie"),
    Shows("Shows", "tv"),
}

/** TMDB client with a plain file cache, so everything seen once works offline. Blocking: call on IO. */
class Tmdb(filesDir: File) {
    private val dir = File(filesDir, "tmdb").apply { mkdirs() }
    val enabled = BuildConfig.TMDB_KEY.isNotEmpty()

    fun cached(feed: Feed): List<Title> = read(file(feed))?.let(::parseList).orEmpty()

    fun isStale(feed: Feed) = System.currentTimeMillis() - file(feed).lastModified() !in 0..MAX_AGE_MS

    /** Null when the network or the API fails; the caller keeps what it has. */
    fun fetch(feed: Feed): List<Title>? =
        download("/trending/${feed.path}/week", file(feed), ::parseList)?.takeIf { it.isNotEmpty() }

    fun cachedExtra(title: Title): Extra? = read(file(title))?.let(::parseExtra)

    fun fetchExtra(title: Title): Extra? =
        download("/${if (title.tv) "tv" else "movie"}/${title.id}", file(title), ::parseExtra, "&append_to_response=credits")

    private fun file(feed: Feed) = File(dir, "feed-${feed.path}.json")
    private fun file(title: Title) = File(dir, "title-${title.tv}-${title.id}.json")

    private fun read(file: File) = runCatching { file.readText() }.getOrNull()

    private fun <T> download(path: String, into: File, parse: (String) -> T, query: String = ""): T? = runCatching {
        val key = BuildConfig.TMDB_KEY
        val bearer = key.startsWith("eyJ")
        val auth = if (bearer) "" else "&api_key=$key"
        val url = "${BuildConfig.TMDB_API}$path?language=${Locale.getDefault().toLanguageTag()}$query$auth"
        val body = httpGet(url, if (bearer) key else null).decodeToString()
        parse(body).also { into.writeAtomically(body.encodeToByteArray()) }
    }.getOrNull()

    companion object {
        private const val MAX_AGE_MS = 6 * 60 * 60 * 1000L

        fun parseList(body: String): List<Title> = runCatching {
            val results = JSONObject(body).getJSONArray("results")
            (0 until results.length()).map { results.getJSONObject(it) }
                .filter { it.optString("media_type") != "person" }
                .map { o ->
                    val tv = o.has("name") && !o.has("title")
                    Title(
                        id = o.getInt("id"),
                        tv = tv,
                        name = o.text(if (tv) "name" else "title"),
                        year = o.text(if (tv) "first_air_date" else "release_date").take(4),
                        rating = o.optDouble("vote_average", 0.0),
                        genres = o.optJSONArray("genre_ids")
                            ?.let { ids -> (0 until ids.length()).mapNotNull { GENRES[ids.optInt(it)] } }
                            .orEmpty().take(2).joinToString(", "),
                        overview = o.text("overview"),
                        poster = o.text("poster_path").ifEmpty { null },
                        backdrop = o.text("backdrop_path").ifEmpty { null },
                    )
                }
        }.getOrDefault(emptyList())

        fun parseExtra(body: String): Extra {
            val o = JSONObject(body)
            val minutes = o.optInt("runtime")
            val seasons = o.optInt("number_of_seasons")
            val genres = o.optJSONArray("genres")
                ?.let { g -> (0 until g.length()).map { g.getJSONObject(it).text("name") } }.orEmpty()
            val cast = o.optJSONObject("credits")?.optJSONArray("cast")
                ?.let { c -> (0 until minOf(5, c.length())).map { c.getJSONObject(it).text("name") } }.orEmpty()
            return Extra(
                tagline = o.text("tagline"),
                facts = listOf(
                    if (minutes > 0) "${minutes / 60}h ${minutes % 60}m" else "",
                    if (seasons > 0) "$seasons season" + (if (seasons > 1) "s" else "") else "",
                    genres.joinToString(", "),
                ).filter { it.isNotEmpty() }.joinToString("  ·  "),
                cast = cast.joinToString(", "),
            )
        }

        private fun JSONObject.text(key: String) = if (isNull(key)) "" else optString(key)

        private val GENRES = mapOf(
            28 to "Action", 12 to "Adventure", 16 to "Animation", 35 to "Comedy", 80 to "Crime",
            99 to "Documentary", 18 to "Drama", 10751 to "Family", 14 to "Fantasy", 36 to "History",
            27 to "Horror", 10402 to "Music", 9648 to "Mystery", 10749 to "Romance", 878 to "Sci-Fi",
            10770 to "TV Movie", 53 to "Thriller", 10752 to "War", 37 to "Western",
            10759 to "Action", 10762 to "Kids", 10763 to "News", 10764 to "Reality", 10765 to "Sci-Fi",
            10766 to "Soap", 10767 to "Talk", 10768 to "Politics",
        )
    }
}

fun httpGet(url: String, bearer: String? = null): ByteArray {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 8_000
        connection.readTimeout = 10_000
        bearer?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
        if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
        return connection.inputStream.use { it.readBytes() }
    } finally {
        connection.disconnect()
    }
}

fun File.writeAtomically(bytes: ByteArray) {
    val temp = File.createTempFile("part", null, parentFile)
    temp.writeBytes(bytes)
    if (!temp.renameTo(this)) temp.delete()
}
