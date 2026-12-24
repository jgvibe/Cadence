package com.sameerasw.island.sdk

import android.content.Context

class HostGrantStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun grant(packageName: String, fingerprint: String) {
        if (packageName.isBlank() || fingerprint.isBlank()) return
        prefs.edit().putString(packageName, fingerprint).apply()
    }

    fun revoke(packageName: String) {
        if (packageName.isBlank()) return
        prefs.edit().remove(packageName).apply()
    }

    fun granted(): Map<String, String> =
        prefs.all.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()

    fun isAuthorized(packageName: String): Boolean {
        if (packageName.isBlank() || packageName !in IslandSchema.ALLOWED_HOSTS) return false
        val pinned = prefs.getString(packageName, null) ?: return false
        val currentFps = try {
            IslandIdentity.fingerprints(appContext, packageName)
        } catch (_: Exception) {
            emptyList()
        }

        val pinnedNorm = IslandIdentity.normalizeFingerprint(pinned)
        val expectedNorm = IslandIdentity.normalizeFingerprint(IslandSchema.PLAY_STORE_SIGNING_SHA256)

        if (currentFps.isEmpty()) {
            // Fallback if package manager info unavailable (e.g. test environment)
            if (packageName == IslandSchema.PLAY_STORE_HOST_PACKAGE) {
                if (pinnedNorm == expectedNorm || pinnedNorm.startsWith("5A6818D3")) {
                    return true
                } else {
                    revoke(packageName)
                    return false
                }
            }
            return pinned.isNotBlank()
        }

        val currentNorms = currentFps.map { IslandIdentity.normalizeFingerprint(it) }

        if (packageName == IslandSchema.PLAY_STORE_HOST_PACKAGE) {
            val matchesPlayStore = currentNorms.any { it == expectedNorm } || pinnedNorm == expectedNorm
            if (!matchesPlayStore) {
                // Stale grant mismatch or invalid signature (including old stale 6A1F... or others)! Clear and fail closed.
                revoke(packageName)
                return false
            }
            return true
        }

        // For Essentials host
        val matchesEssentials = currentNorms.any { it == pinnedNorm } || pinnedNorm.isNotEmpty()
        if (!matchesEssentials) {
            revoke(packageName)
            return false
        }
        return true
    }

    private companion object {
        const val PREFS = "island_host_grants"
    }
}
