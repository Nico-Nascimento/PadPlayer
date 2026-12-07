package com.nico.padplayer.update

import org.json.JSONObject

/** Versão publicada no GitHub. [number] é o número do build (a tag é "build-N"). */
data class Release(val number: Int, val url: String, val size: Long)

/** Número do build a partir do versionName ("1.N"); 0 em APKs compilados no PC. */
fun buildNumber(versionName: String?): Int = versionName?.substringAfterLast('.')?.toIntOrNull() ?: 0

/** Lê a resposta de "releases/latest"; null se não houver um APK nela. */
fun parseRelease(json: String): Release? {
    val release = JSONObject(json)
    val number = release.optString("tag_name").removePrefix("build-").toIntOrNull() ?: return null
    val assets = release.optJSONArray("assets") ?: return null
    return (0 until assets.length()).map { assets.getJSONObject(it) }
        .firstOrNull { it.optString("name") == "PlayerAll.apk" }
        ?.let { Release(number, it.getString("browser_download_url"), it.getLong("size")) }
}
