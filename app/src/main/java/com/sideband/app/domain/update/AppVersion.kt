package com.sideband.app.domain.update

data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
)

data class UpdateInfo(
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val asset: ReleaseAsset,
)

data class ParsedVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null,
    val buildCode: Int? = null,
) : Comparable<ParsedVersion> {
    override fun compareTo(other: ParsedVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)

        // Stable release (preRelease == null) is strictly newer than any pre-release of the same version
        if (preRelease == null && other.preRelease != null) return 1
        if (preRelease != null && other.preRelease == null) return -1
        if (preRelease != null && other.preRelease != null) {
            val preCmp = comparePreRelease(preRelease, other.preRelease)
            if (preCmp != 0) return preCmp
        }
        return 0
    }

    private fun comparePreRelease(a: String, b: String): Int {
        val partsA = a.split('.')
        val partsB = b.split('.')
        val count = minOf(partsA.size, partsB.size)
        for (i in 0 until count) {
            val pa = partsA[i]
            val pb = partsB[i]
            if (pa == pb) continue
            val na = pa.toIntOrNull()
            val nb = pb.toIntOrNull()
            return when {
                na != null && nb != null -> na.compareTo(nb)
                na != null -> -1
                nb != null -> 1
                else -> pa.compareTo(pb, ignoreCase = true)
            }
        }
        return partsA.size.compareTo(partsB.size)
    }
}

object AppVersion {
    private val VERSION_REGEX = Regex("""^[vV]?(\d+)\.(\d+)(?:\.(\d+))?(?:-([0-9A-Za-z.-]+))?(?:\+(\d+))?$""")
    private val KNOWN_ABI_TOKENS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")

    fun parse(raw: String): ParsedVersion? {
        val trimmed = raw.trim()
        val match = VERSION_REGEX.matchEntire(trimmed) ?: return null
        val major = match.groupValues[1].toIntOrNull() ?: return null
        val minor = match.groupValues[2].toIntOrNull() ?: return null
        val patch = match.groupValues[3].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
        val pre = match.groupValues[4].takeIf { it.isNotEmpty() }
        val build = match.groupValues[5].takeIf { it.isNotEmpty() }?.toIntOrNull()
        return ParsedVersion(major, minor, patch, pre, build)
    }

    fun isNewer(
        remoteTag: String,
        currentVersionName: String,
        currentVersionCode: Int? = null,
    ): Boolean {
        val remote = parse(remoteTag) ?: return false
        val current = parse(currentVersionName) ?: return false
        val cmp = remote.compareTo(current)
        if (cmp != 0) return cmp > 0
        return if (remote.buildCode != null && currentVersionCode != null) {
            remote.buildCode > currentVersionCode
        } else {
            false
        }
    }

    /**
     * Picks the best APK asset from a GitHub Release for the device's [supportedAbis].
     * Prefers an exact ABI match (in priority order), then a `universal` APK, then a single
     * untagged APK if available.
     */
    fun selectBestApkAsset(
        assets: List<ReleaseAsset>,
        supportedAbis: List<String>,
    ): ReleaseAsset? {
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        if (apks.isEmpty()) return null

        for (abi in supportedAbis) {
            val token = abi.lowercase()
            val match = apks.firstOrNull { it.name.lowercase().contains(token) }
            if (match != null) return match
        }

        val universal = apks.firstOrNull { it.name.lowercase().contains("universal") }
        if (universal != null) return universal

        if (apks.size == 1) return apks.first()

        return apks.firstOrNull { asset ->
            val lower = asset.name.lowercase()
            KNOWN_ABI_TOKENS.none { abi -> lower.contains(abi) }
        }
    }
}
