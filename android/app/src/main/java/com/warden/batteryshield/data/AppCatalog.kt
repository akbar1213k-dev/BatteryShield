package com.warden.batteryshield.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo

object AppCatalog {

    val CRITICAL_PACKAGES = setOf(
        "com.android.settings",
        "com.android.systemui",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.google.android.gms",
        "com.android.shell",
        "android",
    )

    private val SOCIAL_HINTS = listOf(
        "instagram", "tiktok", "musically", "facebook", "fb.watch", "whatsapp", "twitter", "x.com",
        "telegram", "snapchat", "discord", "youtube", "reddit", "pinterest", "linkedin", "tumblr",
        "threads", "signal", "skype", "twitch", "viber", "line", "messenger", "tinder", "badoo",
        "tiktok", "kuaishou", "likee", "clubhouse", "bluesky", "mastodon", "weibo",
    )

    fun queryAll(context: Context): List<BlockedApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved: List<ResolveInfo> = pm.queryIntentActivities(intent, 0)
        val ownPkg = context.packageName
        val seen = mutableSetOf<String>()
        val apps = mutableListOf<BlockedApp>()
        for (ri in resolved) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == ownPkg) continue
            if (!seen.add(pkg)) continue
            val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }
                .getOrElse { pkg.substringAfterLast('.') }
            apps.add(
                BlockedApp(
                    packageName = pkg,
                    label = label,
                    isBlocked = knownSocial(pkg),
                )
            )
        }
        return apps.sortedBy { it.label.lowercase() }
    }

    fun knownSocial(packageName: String): Boolean =
        SOCIAL_HINTS.any { packageName.contains(it, ignoreCase = true) }

    fun labelFor(context: Context, packageName: String): String =
        if (packageName.isBlank()) "—" else {
            val pm = context.packageManager
            runCatching {
                pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
            }.getOrElse { packageName.substringAfterLast('.') }
        }

    fun isCritical(packageName: String): Boolean = packageName in CRITICAL_PACKAGES

    fun currentLauncher(context: Context): String? {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = pm.resolveActivity(intent, 0) ?: return null
        return resolved.activityInfo?.packageName?.takeIf { it != "android" }
    }
}