package com.sameerasw.island.sdk

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

object IslandIdentity {
    @Suppress("DEPRECATION")
    fun fingerprints(context: Context, packageName: String?): List<String> = try {
        if (packageName.isNullOrBlank()) return emptyList()
        val pm = context.packageManager
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
            val list = mutableListOf<android.content.pm.Signature>()
            signingInfo?.apkContentsSigners?.let { list.addAll(it) }
            signingInfo?.signingCertificateHistory?.let { list.addAll(it) }
            list.distinct()
        } else {
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES).signatures?.toList() ?: emptyList()
        }
        signatures.mapNotNull { signature ->
            val bytes = signature?.toByteArray() ?: return@mapNotNull null
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }.uppercase()
        }
    } catch (_: Exception) {
        emptyList()
    }

    fun fingerprint(context: Context, packageName: String?): String? {
        val list = fingerprints(context, packageName)
        return if (list.isNotEmpty()) list.joinToString(",") else null
    }

    fun normalizeFingerprint(fp: String?): String {
        if (fp.isNullOrBlank()) return ""
        return fp.replace(":", "").replace(",", "").replace(" ", "").uppercase()
    }

    fun shortFingerprint(fingerprint: String?): String = try {
        val norm = normalizeFingerprint(fingerprint)
        if (norm.length < 16) return norm
        norm.chunked(2).take(8).joinToString(":").uppercase()
    } catch (_: Exception) {
        ""
    }

    fun label(context: Context, packageName: String?): String = try {
        if (packageName.isNullOrBlank()) return ""
        val pm = context.packageManager
        pm.getApplicationInfo(packageName, 0).loadLabel(pm).toString()
    } catch (_: Exception) {
        packageName ?: ""
    }
}
