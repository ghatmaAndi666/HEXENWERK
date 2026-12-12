package com.criapix.fm1droid.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL
import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.json.JSONArray
import android.graphics.Bitmap
import android.graphics.BitmapFactory

@Serializable
data class CatalogEntry(
  val id: String,
  val name: String,
  val version: String = "",
  val author: String = "",
  val license: String = "",
  val about: String = "",
  val repo: String = "",
  @SerialName("package") val pkg: String? = null,
  val byo: Boolean = false,
  val download: String? = null,
  val hub: String? = null,
  val image: String? = null,
  val kind: String = "",
  val sha256: String? = null,
  val assetId: String? = null,
  val releaseTag: String? = null,
) {
  val url: String? get() = pkg ?: download
}

@Serializable
private data class CatalogFile(val firmwares: List<CatalogEntry> = emptyList())

object Catalog {
  const val URL = "https://raw.githubusercontent.com/joakimeriksson/fm1-emu/master/web/firmwares.json"
  const val MAX_BYTES = 8 * 1024 * 1024
  private val json = Json { ignoreUnknownKeys = true }

  /** Entries without a download address are left out. */
  fun parse(text: String): List<CatalogEntry> = json.decodeFromString<CatalogFile>(text).firmwares.filter { it.url != null }

  private const val HUB = "https://thefirmwarehub.com"
  private const val DAY = 86_400_000L
  private val lock = kotlinx.coroutines.sync.Mutex()
  suspend fun fetch(dir: File): List<CatalogEntry> = withContext(Dispatchers.IO) {
    lock.lock()
    try {
      val cached = File(dir, "hub-catalog.json")
      val stamp = File(dir, "hub-last-attempt")
      if (!stamp.exists() || System.currentTimeMillis() - stamp.lastModified() >= DAY) {
        stamp.writeText("attempt")
        try {
          val bytes = get("$HUB/catalog.json", 8 * 1024 * 1024)
          parseHub(bytes.decodeToString()) // validate before replacing the cache
          val tmp = File(dir, "hub-catalog.tmp"); tmp.writeBytes(bytes)
          java.nio.file.Files.move(tmp.toPath(), cached.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) { if (!cached.isFile) throw e }
      }
      if (!cached.isFile) error("Firmware Hub offline – später erneut versuchen")
      val hubEntries = parseHub(cached.readText())
      // Preserve source IDs of already-installed firmware when the old catalogue uses another ID.
      val legacy = File(dir,"legacy-catalog.json")
      if (!legacy.exists() || System.currentTimeMillis()-legacy.lastModified() >= DAY) {
        runCatching { legacy.writeBytes(get(URL, 8 * 1024 * 1024)) }
      }
      val old = runCatching { parse(legacy.readText()) }.getOrDefault(emptyList())
      val result = hubEntries.map { h ->
        val match = old.firstOrNull { it.hub == h.id || it.id == h.id }
        if(match != null) h.copy(id=match.id) else h
      }
      (result + old.filter { it.byo && it.url?.startsWith("https://") == true && !it.url.orEmpty().contains("thefirmwarehub.com") }).distinctBy { it.id }
    } finally { lock.unlock() }
  }
  fun parseHub(text: String): List<CatalogEntry> {
    val arr=JSONObject(text).getJSONArray("firmwares")
    return (0 until arr.length()).mapNotNull { i ->
      val e=arr.getJSONObject(i)
      fun str(k:String):String = if(e.isNull(k)) "" else e.optString(k,"")
      val dev=e.optJSONArray("devices")
      if(dev!=null && dev.length()>0 && (0 until dev.length()).none { dev.optString(it)=="m-vave-fm-1" }) return@mapNotNull null
      val repo=str("repo").takeIf { it.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) } ?: return@mapNotNull null
      val id=str("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
      val sha=str("sha256").takeIf { it.matches(Regex("[a-fA-F0-9]{64}")) }
      val pkg=str("pkg").substringAfterLast('/').takeIf { it.endsWith(".fwsc",true) }
      val tag=str("tag").takeIf { it.isNotBlank() }
      val asset=str("asset").substringBefore(' ').takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
      val kind=e.optJSONArray("kind")?.optString(0) ?: str("kind")
      val image=str("card").takeIf { it.startsWith("fw/cards/") && !it.contains("..") }?.let { "$HUB/$it" }
      // A repository-relative picture from the author is a fallback when a mirrored card is absent.
      val original=e.optJSONObject("fmhub")?.optJSONObject("data")?.optString("image", "").orEmpty().takeIf { it.isNotBlank() && !it.contains("..") && !it.contains(":") }
      val fallback=original?.let { "https://raw.githubusercontent.com/$repo/HEAD/"+it.trimStart('/') }
      // Only packages with a maker's tagged release and a catalogue hash are installable.
      CatalogEntry(id=id,name=str("name").ifBlank { id },version=str("version"),author=str("author"),license=str("lic"),about=str("what"),repo="https://github.com/$repo",pkg=if(sha!=null && pkg!=null && tag!=null) pkg else null,hub=id,image=image ?: fallback,kind=kind,sha256=sha,assetId=asset,releaseTag=tag)
    }
  }
  suspend fun downloadEntry(e: CatalogEntry): ByteArray = withContext(Dispatchers.IO) {
    if(e.hub == null || e.sha256 == null) return@withContext download(e.url ?: error("Kein Download"))
    val repo=e.repo.removePrefix("https://github.com/")
    require(repo.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")))
    val tag=e.releaseTag ?: error("Kein Hersteller-Release")
    val pkg=e.pkg ?: error("Kein geprüftes Paket")
    val enc=java.net.URLEncoder.encode(tag,"UTF-8").replace("+","%20")
    val release=JSONObject(get("https://api.github.com/repos/$repo/releases/tags/$enc", 2*1024*1024).decodeToString())
    val assets=release.getJSONArray("assets")
    val candidates=(0 until assets.length()).map { assets.getJSONObject(it) }
    val a=candidates.firstOrNull { e.assetId!=null && it.optString("id")==e.assetId }
      ?: candidates.firstOrNull { it.optString("name")==pkg }
      ?: candidates.filter { it.optString("name").endsWith(".fwsc",true) }.singleOrNull()
      ?: error("Kein eindeutiges .fwsc im Hersteller-Release")
    val url=a.getString("browser_download_url")
    require(url.startsWith("https://github.com/"))
    val bytes=download(url)
    val hash=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){ "%02x".format(it) }
    check(hash.equals(e.sha256,true)){ "Prüfsumme stimmt nicht – Download verworfen" }
    bytes
  }
  suspend fun preview(dir: File, url: String): Bitmap? = withContext(Dispatchers.IO) {
    try {
      require(url.startsWith("https://thefirmwarehub.com/fw/cards/") || url.startsWith("https://raw.githubusercontent.com/"))
      val cache=File(dir,"hub-previews").apply { mkdirs() }
      val key=MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString(""){ "%02x".format(it) }
      val file=File(cache,key)
      fun decode(bytes:ByteArray):Bitmap? {
        val o=BitmapFactory.Options().apply { inJustDecodeBounds=true }; BitmapFactory.decodeByteArray(bytes,0,bytes.size,o)
        if(o.outWidth !in 1..2048 || o.outHeight !in 1..2048) return null
        return BitmapFactory.decodeByteArray(bytes,0,bytes.size)
      }
      if(file.isFile) decode(file.readBytes())?.let { return@withContext it }
      val bytes=get(url, 1024*1024); val image=decode(bytes) ?: return@withContext null
      file.writeBytes(bytes); image
    } catch(e: Exception) { null }
  }

  /** https only, at most [MAX_BYTES]. */
  suspend fun download(url: String): ByteArray = withContext(Dispatchers.IO) {
    require(url.startsWith("https://")) { "only https downloads are allowed" }
    get(url, MAX_BYTES)
  }

  private fun get(url: String, limit: Int): ByteArray {
    val c = URL(url).openConnection() as HttpURLConnection
    c.setRequestProperty("User-Agent", "HEXENWERK-FM/0.4 (Android firmware emulator)")
    c.connectTimeout = 15_000
    c.readTimeout = 15_000
    c.instanceFollowRedirects = true
    try {
      check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
      c.inputStream.use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
          val n = input.read(buf)
          if (n < 0) break
          out.write(buf, 0, n)
          check(out.size() <= limit) { "file too large" }
        }
        return out.toByteArray()
      }
    } finally {
      c.disconnect()
    }
  }
}
