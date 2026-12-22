package com.example.khitomiviewer.util

import android.content.Context
import coil3.ImageLoader
import coil3.gif.GifDecoder
import coil3.network.NetworkHeaders
import kotlin.concurrent.Volatile

val hitomiHeaders = NetworkHeaders.Builder().set("Referer", "https://hitomi.la/").build()

private val animatedImageLoaderLock = Any()

@Volatile
private var animatedImageLoader: ImageLoader? = null

fun animatedImageLoader(context: Context): ImageLoader {
  animatedImageLoader?.let { return it }
  return synchronized(animatedImageLoaderLock) {
    animatedImageLoader ?: ImageLoader.Builder(context.applicationContext)
      .components { add(GifDecoder.Factory()) }
      .build()
      .also { animatedImageLoader = it }
  }
}

private const val LEGACY_THUMB_HOST = "tn.hitomi.la"
private val thumbnailHash = Regex("[0-9a-z]{40,}")

fun decodeThumbnail(
  url: String,
  mList: List<String>,
  thumbChar2: String,
  thumbChar1: String,
  isAvifFormat: Boolean
): String {
  // OnlineRepository already supplies CDN URLs. Only legacy hosts need gg.js routing.
  if (LEGACY_THUMB_HOST !in url) {
    return if (isAvifFormat && thumbnailHash.containsMatchIn(url)) url.replace("webp", "avif") else url
  }
  val hash = thumbnailHash.find(url)?.value ?: return url
  val key = "${hash.last()}${hash[hash.length - 3]}${hash[hash.length - 2]}".toInt(16).toString()
  val ch = if (key in mList) thumbChar2 else thumbChar1
  val webpUrl = url.replace(LEGACY_THUMB_HOST, "${ch}tn.gold-usergeneratedcontent.net")
  return if (isAvifFormat) webpUrl.replace("webp", "avif") else webpUrl
}

fun previewThumbnailUrl(
  hash: String,
  useAvif: Boolean,
  mList: List<String>,
  thumbChar2: String,
  thumbChar1: String
): String {
  val last = hash.last()
  val pair = hash.substring(hash.length - 3, hash.length - 1)
  val subdomainKey = "$last${hash[hash.length - 3]}${hash[hash.length - 2]}".toInt(16).toString()
  val ch = if (subdomainKey in mList) thumbChar2 else thumbChar1
  val dir = if (useAvif) "avifsmalltn" else "webpsmalltn"
  val ext = if (useAvif) "avif" else "webp"
  return "https://${ch}tn.gold-usergeneratedcontent.net/$dir/$last/$pair/$hash.$ext"
}
