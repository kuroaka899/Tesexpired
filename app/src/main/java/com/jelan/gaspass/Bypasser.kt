package com.jelan.gaspass

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class BypassException(message: String, val statusCode: Int = 500) : Exception(message)

data class ProviderInfo(
    val provider: String,
    val hostname: String,
    val matchedDomain: String?,
    val slug: String?
)

data class BypassResult(
    val status: Int,
    val input: String,
    val url: String,
    val message: String?,
    val provider: ProviderInfo
)

/**
 * Port dari skiplink.js (Skip Link Bypass Scraper by XvnSynC).
 * Memakai layanan https://sannxyz.my.id/ untuk memproses link.
 */
object Bypasser {

    private const val BASE_URL = "https://sannxyz.my.id/"
    private const val PROCESS_URL = "https://sannxyz.my.id/process"
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val PROVIDERS: List<Pair<String, List<String>>> = listOf(
        "sfl" to listOf("sfl.gl", "sfl.ink", "sfl.io", "sfl.xyz"),
        "movelink" to listOf("movelink.id", "movelink.my.id", "movelink.site", "movelink.xyz", "movelink.co"),
        "safelink" to listOf("safelink.id", "safelink.my.id", "safelinku.com", "safelinkblogger.com"),
        "ouo" to listOf("ouo.io", "ouo.press"),
        "shrink" to listOf("shrinkme.io", "shrinkearn.com", "shrinke.me"),
        "linkvertise" to listOf("linkvertise.com", "link-to.net", "link-hub.net", "link-target.net"),
        "shorte" to listOf("sh.st", "gestyy.com", "corneey.com"),
        "adfly" to listOf("adf.ly", "j.gs", "q.gs", "u.bb"),
        "cuty" to listOf("cuty.io", "cutty.app"),
        "exe" to listOf("exe.io", "exey.io"),
        "fc" to listOf("fc.lc", "fc-lc.xyz"),
        "gplinks" to listOf("gplinks.co"),
        "lootlabs" to listOf("loot-link.com", "lootdest.org", "loot-links.com"),
        "shorte_st" to listOf("shorte.st"),
        "sub4unlock" to listOf("sub4unlock.com", "sub2unlock.com", "sub2unlock.net"),
        "bitly" to listOf("bit.ly"),
        "tinyurl" to listOf("tinyurl.com"),
        "mboost" to listOf("mboost.me")
    )

    private class HttpResult(val status: Int, val body: String, val setCookies: List<String>)

    private class Extracted(val url: String?, val message: String?, val serverOk: Boolean?)

    // ---------------------------------------------------------------- public API

    fun bypass(rawInput: String): BypassResult {
        val (href, info) = inspectUrl(rawInput)

        val commonHeaders = mapOf(
            "User-Agent" to UA,
            "Accept-Language" to "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7"
        )

        // 1. Ambil halaman awal: token CSRF + cookie sesi
        val page = request(
            BASE_URL, "GET",
            commonHeaders + ("Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"),
            null, 20000
        )
        if (page.status < 200 || page.status >= 400) {
            throw BypassException("Gagal memuat halaman awal (HTTP ${page.status})", page.status)
        }

        val cookieHeader = buildCookieHeader(page.setCookies)
        val (csrfName, csrfHash) = extractCsrf(page.body)
        if (csrfHash.isEmpty()) {
            throw BypassException("Token CSRF tidak ditemukan pada halaman", 502)
        }

        // 2. Kirim URL ke endpoint proses
        val form = "${enc(csrfName)}=${enc(csrfHash)}&url=${enc(href)}"
        val postHeaders = HashMap<String, String>(commonHeaders)
        postHeaders["Accept"] = "application/json, text/plain, */*"
        postHeaders["Content-Type"] = "application/x-www-form-urlencoded; charset=UTF-8"
        postHeaders["X-Requested-With"] = "XMLHttpRequest"
        postHeaders["Origin"] = "https://sannxyz.my.id"
        postHeaders["Referer"] = BASE_URL
        if (cookieHeader.isNotEmpty()) postHeaders["Cookie"] = cookieHeader

        val res = request(PROCESS_URL, "POST", postHeaders, form, 40000)
        val extracted = extractSkipLink(res.body)

        if (res.status >= 400 || extracted.serverOk == false) {
            val code = if (res.status >= 400) res.status else 400
            throw BypassException(extracted.message ?: "Permintaan gagal (HTTP ${res.status})", code)
        }

        val target = extracted.url
            ?: throw BypassException("Link tujuan tidak ditemukan pada respons", 404)

        return BypassResult(
            status = if (res.status == 0) 200 else res.status,
            input = href,
            url = target,
            message = extracted.message,
            provider = info
        )
    }

    // ---------------------------------------------------------------- URL handling

    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)) return trimmed
        return "https://$trimmed"
    }

    private fun detectProvider(hostname: String): Pair<String, String?> {
        val host = hostname.lowercase().removePrefix("www.")
        if (host.isEmpty()) return "unknown" to null

        for ((provider, domains) in PROVIDERS) {
            for (domain in domains) {
                if (host == domain || host.endsWith(".$domain")) return provider to domain
            }
        }
        val parts = host.split('.')
        val baseName = if (parts.size > 1) parts[0] else host
        return (if (baseName.isEmpty()) "unknown" else baseName) to host
    }

    private fun inspectUrl(rawInput: String): Pair<String, ProviderInfo> {
        val normalized = normalizeUrl(rawInput)
        if (normalized.isEmpty()) {
            throw BypassException("Input URL skip link kosong atau tidak valid", 400)
        }

        val parsed = try {
            URL(normalized)
        } catch (e: Exception) {
            throw BypassException("Format URL tidak valid", 400)
        }

        val protocol = parsed.protocol?.lowercase()
        val hostname = parsed.host?.lowercase().orEmpty()
        if ((protocol != "http" && protocol != "https") || !hostname.contains('.')) {
            throw BypassException("Format URL tidak valid", 400)
        }

        val (provider, matched) = detectProvider(hostname)
        val slug = parsed.path.orEmpty().trim('/').ifEmpty { null }

        return parsed.toString() to ProviderInfo(provider, hostname, matched, slug)
    }

    // ---------------------------------------------------------------- HTTP

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun request(
        urlStr: String,
        method: String,
        headers: Map<String, String>,
        body: String?,
        timeoutMs: Int
    ): HttpResult {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.instanceFollowRedirects = true
            for ((k, v) in headers) conn.setRequestProperty(k, v)

            if (body != null) {
                conn.doOutput = true
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }

            val status = conn.responseCode
            val stream = if (status >= 400) conn.errorStream else conn.inputStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""

            val cookies = ArrayList<String>()
            conn.headerFields?.forEach { (key, values) ->
                if (key != null && key.equals("Set-Cookie", ignoreCase = true) && values != null) {
                    cookies.addAll(values)
                }
            }
            return HttpResult(status, text, cookies)
        } catch (e: java.net.UnknownHostException) {
            throw BypassException("Tidak ada koneksi internet", 503)
        } catch (e: java.net.SocketTimeoutException) {
            throw BypassException("Koneksi timeout, coba lagi", 504)
        } catch (e: java.io.IOException) {
            throw BypassException("Gagal terhubung: ${e.message ?: "kesalahan jaringan"}", 503)
        } finally {
            conn.disconnect()
        }
    }

    private fun buildCookieHeader(setCookies: List<String>): String {
        val map = LinkedHashMap<String, String>()
        for (entry in setCookies) {
            val pair = entry.split(';')[0].trim()
            val idx = pair.indexOf('=')
            if (idx > 0) map[pair.substring(0, idx).trim()] = pair.substring(idx + 1).trim()
        }
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    // ---------------------------------------------------------------- parsing

    private fun extractCsrf(html: String): Pair<String, String> {
        val inputRegex = Regex("<input[^>]*>", RegexOption.IGNORE_CASE)
        val nameRegex = Regex("name=[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE)
        val valueRegex = Regex("value=[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE)

        for (m in inputRegex.findAll(html)) {
            val tag = m.value
            val name = nameRegex.find(tag)?.groupValues?.get(1) ?: continue
            if (!name.contains("csrf", ignoreCase = true)) continue
            val value = valueRegex.find(tag)?.groupValues?.get(1) ?: continue
            if (value.isNotEmpty()) return name to value
        }
        return "csrf_test_name" to ""
    }

    private fun stripTags(str: String): String {
        return str
            .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun isIgnoredHost(u: String): Boolean =
        u.contains("sannxyz.my.id") || u.contains("sfl.gl")

    private fun extractUrlsFromText(text: String): List<String> {
        val seen = LinkedHashSet<String>()
        val regex = Regex("https?://[^\\s\"'<>\\\\)]+", RegexOption.IGNORE_CASE)
        for (m in regex.findAll(text)) {
            val cleaned = m.value.trimEnd('.', ',', ';')
            if (!isIgnoredHost(cleaned)) seen.add(cleaned)
        }
        return seen.toList()
    }

    private fun extractSkipLink(body: String): Extracted {
        var url: String? = null
        var message: String? = null
        var serverOk: Boolean? = null

        val json: JSONObject? = try {
            JSONObject(body.trim())
        } catch (e: Exception) {
            null
        }

        val hrefRegex = Regex("href=[\"'](https?://[^\"']+)[\"']", RegexOption.IGNORE_CASE)
        val dataRegex = Regex(
            "data-(?:url|link|href|target)=[\"'](https?://[^\"']+)[\"']",
            RegexOption.IGNORE_CASE
        )
        val httpRegex = Regex("^https?://", RegexOption.IGNORE_CASE)

        if (json != null) {
            (json.opt("ok") as? Boolean)?.let { serverOk = it }
            (json.opt("message") as? String)?.let { message = it.trim() }

            val directKeys = listOf("skip_link", "skiplink", "url", "target", "destination", "link", "result")
            for (key in directKeys) {
                val v = json.opt(key) as? String ?: continue
                if (httpRegex.containsMatchIn(v) && !v.contains("sfl.gl")) {
                    url = v.trim()
                    break
                }
            }

            val html = json.opt("html") as? String
            if (!html.isNullOrEmpty()) {
                if (url == null) {
                    val dataUrl = dataRegex.find(html)?.groupValues?.get(1)
                    val hrefUrl = hrefRegex.find(html)?.groupValues?.get(1)
                    val textUrls = extractUrlsFromText(html)
                    url = when {
                        dataUrl != null && !dataUrl.contains("sfl.gl") -> dataUrl.trim()
                        hrefUrl != null && !isIgnoredHost(hrefUrl) -> hrefUrl.trim()
                        textUrls.isNotEmpty() -> textUrls[0]
                        else -> null
                    }
                }
                if (message.isNullOrEmpty()) {
                    val plain = stripTags(html)
                    if (plain.isNotEmpty()) message = plain
                }
            }

            if (url == null) {
                // org.json meng-escape "/" menjadi "\/" saat toString, kembalikan dulu
                val found = extractUrlsFromText(json.toString().replace("\\/", "/"))
                if (found.isNotEmpty()) url = found[0]
            }
        } else {
            val hrefUrl = hrefRegex.find(body)?.groupValues?.get(1)
            val textUrls = extractUrlsFromText(body)
            url = when {
                hrefUrl != null && !isIgnoredHost(hrefUrl) -> hrefUrl.trim()
                textUrls.isNotEmpty() -> textUrls[0]
                else -> null
            }
            val plain = stripTags(body)
            if (plain.isNotEmpty()) message = plain
        }

        return Extracted(url, if (message.isNullOrEmpty()) null else message, serverOk)
    }
}
