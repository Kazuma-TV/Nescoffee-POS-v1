package com.example.data.qris

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build

data class LaunchableAppEntry(
    val packageName: String,
    val label: String,
    val isRecommended: Boolean,
    val isInstalled: Boolean,
    val icon: Drawable? = null
)

object LauncherAppsHelper {

    val RECOMMENDED_KEYWORDS = listOf(
        "gopay",
        "gobiz",
        "gojek",
        "dana",
        "ovo",
        "shopee",
        "shopeepay",
        "linkaja",
        "bca",
        "mandiri",
        "livin",
        "bni",
        "bri",
        "brimo",
        "btn",
        "cimb",
        "octo",
        "permata",
        "seabank",
        "jago",
        "blu",
        "neo",
        "qris",
        "merchant",
        "kasir",
        "pay",
        "wallet",
        "bank",
        "sakuku",
        "isaku"
    )

    fun isRecommendedPackageOrLabel(packageName: String, label: String): Boolean {
        val hay = "${packageName.lowercase()} ${label.lowercase()}"
        return RECOMMENDED_KEYWORDS.any { hay.contains(it) }
    }

    fun loadLaunchableApps(
        context: Context,
        selectedPackages: Set<String>
    ): List<LaunchableAppEntry> {
        val pm = context.packageManager
        val selfPkg = context.packageName
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        } catch (_: Exception) {
            emptyList()
        }

        val byPkg = linkedMapOf<String, LaunchableAppEntry>()
        for (ri in resolveInfos) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == selfPkg || byPkg.containsKey(pkg)) continue
            val label = runCatching { ri.loadLabel(pm).toString() }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: pkg
            val icon = runCatching { ri.loadIcon(pm) }.getOrNull()
            byPkg[pkg] = LaunchableAppEntry(
                packageName = pkg,
                label = label,
                isRecommended = isRecommendedPackageOrLabel(pkg, label),
                isInstalled = true,
                icon = icon
            )
        }

        // Preserve any saved/selected packages that may currently be uninstalled or non-launcher
        for (savedPkg in selectedPackages) {
            if (!byPkg.containsKey(savedPkg) && savedPkg != selfPkg) {
                val appInfo = try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getApplicationInfo(savedPkg, PackageManager.ApplicationInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getApplicationInfo(savedPkg, 0)
                    }
                } catch (_: Exception) {
                    null
                }
                val label = appInfo?.let {
                    runCatching { pm.getApplicationLabel(it).toString() }.getOrNull()
                }?.takeIf { it.isNotBlank() } ?: savedPkg
                val icon = appInfo?.let { runCatching { pm.getApplicationIcon(it) }.getOrNull() }
                byPkg[savedPkg] = LaunchableAppEntry(
                    packageName = savedPkg,
                    label = label,
                    isRecommended = isRecommendedPackageOrLabel(savedPkg, label),
                    isInstalled = appInfo != null,
                    icon = icon
                )
            }
        }

        return byPkg.values.sortedWith(
            compareByDescending<LaunchableAppEntry> { it.packageName in selectedPackages }
                .thenByDescending { it.isRecommended }
                .thenBy { it.label.lowercase() }
        )
    }
}
