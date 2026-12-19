package com.bscan.app.feature.update

/**
 * What the app needs to know about the newest build, published as a small JSON file next to the source.
 *
 * Deliberately plain text with no code in it: the app reads four numbers and a URL, checks the download against the
 * SHA-256, and lets Android's installer make the final decision. Nothing here can tell the app to do anything else.
 */
data class UpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val apkBytes: Long,
    val sha256: String,
) {
    /** True when [installedVersionCode] is older than this build. */
    fun isNewerThan(installedVersionCode: Int): Boolean = versionCode > installedVersionCode

    companion object {
        /**
         * Parses the published file. Returns null rather than throwing: a malformed file must not crash the app or
         * be treated as "no update" by accident - the caller decides what to say.
         */
        fun parse(json: String): UpdateManifest? {
            // A flat file of five fields, read with five patterns rather than a JSON library: org.json is an
            // Android stub that returns nothing in a JVM unit test, and this file is published by us in a shape we
            // control. Anything missing or malformed gives null, never a half-read manifest.
            fun field(name: String): String? {
                val pattern = "\"" + name + "\"\\s*:\\s*\"([^\"]*)\""
                return Regex(pattern).find(json)?.groupValues?.get(1)
            }

            fun number(name: String): Long? {
                val pattern = "\"" + name + "\"\\s*:\\s*(-?\\d+)"
                return Regex(pattern).find(json)?.groupValues?.get(1)?.toLongOrNull()
            }

            val versionCode = number("versionCode") ?: return null
            val versionName = field("versionName") ?: return null
            val apkUrl = field("apkUrl") ?: return null
            val apkBytes = number("apkBytes") ?: return null
            val sha256 = field("sha256") ?: return null
            if (versionCode <= 0 || versionCode > Int.MAX_VALUE) return null
            if (versionName.isBlank()) return null
            if (!apkUrl.startsWith("https://")) return null
            if (apkBytes <= 0) return null
            if (sha256.length != 64) return null
            return UpdateManifest(versionCode.toInt(), versionName, apkUrl, apkBytes, sha256.lowercase())
        }
    }
}
