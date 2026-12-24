package com.scanfi.app.feature.update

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
    /** A patch from one specific published build, when there is one. Absent means: download the whole APK. */
    val patch: Patch? = null,
    /**
     * Patches from further published builds, so more than one phone gets a small update. The single [patch] above is
     * the older shape and stays honoured; this list is additive, and a build that predates it simply ignores it.
     */
    val patches: List<Patch> = emptyList(),
) {
    /**
     * A delta from exactly [fromVersionCode] to this build. Only useful to a phone running that exact build, and
     * [fromSha256] pins the exact APK the patch was built against: a versionCode alone would accept a different
     * build of the same number, which would rebuild the wrong bytes.
     */
    data class Patch(
        val fromVersionCode: Int,
        val fromSha256: String,
        val url: String,
        val bytes: Long,
        val sha256: String,
    )

    /** Every patch this build publishes, the single-field one included. */
    val allPatches: List<Patch>
        get() = (listOfNotNull(patch) + patches).distinctBy { it.fromVersionCode }

    /** The patch this phone can use, or null when it has to take the whole APK. */
    fun patchFor(installedVersionCode: Int): Patch? =
        allPatches.firstOrNull { it.fromVersionCode == installedVersionCode }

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
            // The top-level fields are read from the text before the patches array, so a field name that also
            // appears inside a patch entry (bytes, sha256) can never be mistaken for the app's own.
            val core = if (json.contains("\"patches\"")) json.substringBefore("\"patches\"") else json

            fun field(name: String): String? {
                val pattern = "\"" + name + "\"\\s*:\\s*\"([^\"]*)\""
                return Regex(pattern).find(core)?.groupValues?.get(1)
            }

            fun number(name: String): Long? {
                val pattern = "\"" + name + "\"\\s*:\\s*(-?\\d+)"
                return Regex(pattern).find(core)?.groupValues?.get(1)?.toLongOrNull()
            }

            // The optional "patches" array, read the same way: locate the array's text, then parse each object with
            // the same field/number helpers scoped to that object. A malformed entry is dropped rather than taking
            // the whole manifest down with it - the applier checks the base SHA anyway, so a dropped patch can only
            // cost a phone the small download, never correctness.
            fun objectsInArray(name: String): List<String> {
                val key = Regex("\"" + name + "\"\\s*:\\s*\\[").find(json) ?: return emptyList()
                var i = key.range.last + 1
                var depth = 1
                var inString = false
                var escaped = false
                val out = mutableListOf<String>()
                var start = i
                while (i < json.length && depth > 0) {
                    val c = json[i]
                    when {
                        escaped -> escaped = false
                        c == '\\' && inString -> escaped = true
                        c == '"' -> inString = !inString
                        !inString && c == '[' -> depth++
                        !inString && c == ']' -> {
                            depth--
                            if (depth == 0) {
                                val last = json.substring(start, i).trim().trimEnd(',')
                                if (last.isNotBlank()) out.add(last)
                            }
                        }
                        !inString && c == '{' && depth == 1 -> start = i
                        !inString && c == '}' && depth == 1 -> out.add(json.substring(start, i + 1))
                    }
                    i++
                }
                return out
            }

            val versionCode = number("versionCode") ?: return null
            val versionName = field("versionName") ?: return null
            val apkUrl = field("apkUrl") ?: return null
            val apkBytes = number("apkBytes") ?: return null
            val sha256 = field("sha256") ?: return null
            // The patch fields are all-or-nothing: a half-published patch is a bug in the publishing step, and
            // treating it as "no patch" is safer than downloading something that cannot be applied.
            fun legacy(name: String): String? {
                val pattern = "\"" + name + "\"\\s*:\\s*\"([^\"]*)\""
                return Regex(pattern).find(json)?.groupValues?.get(1)
            }

            fun legacyNumber(name: String): Long? {
                val pattern = "\"" + name + "\"\\s*:\\s*(-?\\d+)"
                return Regex(pattern).find(json)?.groupValues?.get(1)?.toLongOrNull()
            }

            val patchFrom = legacyNumber("patchFromVersionCode")
            val patchFromSha = legacy("patchFromSha256")
            val patchUrl = legacy("patchUrl")
            val patchBytes = legacyNumber("patchBytes")
            val patchSha = legacy("patchSha256")
            val fields = listOf(patchFrom, patchFromSha, patchUrl, patchBytes, patchSha)
            val present = fields.count { it != null }
            val patch = when {
                present == 0 -> null
                present == fields.size -> {
                    if (patchFrom!! <= 0 || !patchUrl!!.startsWith("https://")) return null
                    if (patchBytes!! <= 0 || patchSha!!.length != 64) return null
                    if (patchFromSha!!.length != 64) return null
                    Patch(patchFrom.toInt(), patchFromSha.lowercase(), patchUrl, patchBytes, patchSha.lowercase())
                }
                else -> return null
            }
            val extraPatches = objectsInArray("patches").mapNotNull { objectText ->
                fun f(name: String): String? =
                    Regex("\"" + name + "\"\\s*:\\s*\"([^\"]*)\"").find(objectText)?.groupValues?.get(1)
                fun n(name: String): Long? =
                    Regex("\"" + name + "\"\\s*:\\s*(-?\\d+)").find(objectText)?.groupValues?.get(1)?.toLongOrNull()
                val from = n("fromVersionCode")
                val fromSha = f("fromSha256")
                val url = f("url")
                val bytes = n("bytes")
                val sha = f("sha256")
                if (from == null || from <= 0 || url == null || !url.startsWith("https://")) return@mapNotNull null
                if (bytes == null || bytes <= 0 || sha == null || sha.length != 64) return@mapNotNull null
                if (fromSha == null || fromSha.length != 64) return@mapNotNull null
                Patch(from.toInt(), fromSha.lowercase(), url, bytes, sha.lowercase())
            }
            if (versionCode <= 0 || versionCode > Int.MAX_VALUE) return null
            if (versionName.isBlank()) return null
            if (!apkUrl.startsWith("https://")) return null
            if (apkBytes <= 0) return null
            if (sha256.length != 64) return null
            return UpdateManifest(
                versionCode.toInt(), versionName, apkUrl, apkBytes, sha256.lowercase(), patch, extraPatches,
            )
        }
    }
}
