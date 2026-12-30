package com.stefanvasilescu.tvlauncher.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class AppEntry(
    val pkg: String,
    val activity: String,
    val label: String,
    val system: Boolean,
    val updated: Long,
)

/** Reads launchable apps. Labels are slow to load, so the list is cached for a fast cold start. */
class Apps(private val context: Context) {
    private val pm = context.packageManager
    private val cache = File(context.filesDir, "apps.json")

    fun cached(): List<AppEntry> = runCatching {
        val array = JSONArray(cache.readText())
        List(array.length()) {
            val o = array.getJSONObject(it)
            AppEntry(o.getString("p"), o.getString("a"), o.getString("l"), o.getBoolean("s"), o.getLong("u"))
        }
    }.getOrDefault(emptyList())

    fun load(): List<AppEntry> {
        val known = cached().associateBy { it.pkg }
        val seen = LinkedHashMap<String, AppEntry>()
        for (category in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val query = Intent(Intent.ACTION_MAIN).addCategory(category)
            for (info in pm.queryIntentActivities(query, 0)) {
                val activity = info.activityInfo
                val pkg = activity.packageName
                if (pkg == context.packageName || pkg in seen) continue
                val updated = runCatching { pm.getPackageInfo(pkg, 0).lastUpdateTime }.getOrDefault(0L)
                val label = known[pkg]?.takeIf { it.updated == updated && it.activity == activity.name }?.label
                    ?: info.loadLabel(pm).toString().trim()
                val system = activity.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
                seen[pkg] = AppEntry(pkg, activity.name, label.ifEmpty { pkg }, system, updated)
            }
        }
        val list = seen.values.sortedBy { it.label.lowercase() }
        val json = JSONArray()
        list.forEach {
            json.put(
                JSONObject().put("p", it.pkg).put("a", it.activity).put("l", it.label)
                    .put("s", it.system).put("u", it.updated),
            )
        }
        runCatching { cache.writeText(json.toString()) }
        return list
    }

    fun banner(app: AppEntry): Drawable? = runCatching {
        pm.getActivityBanner(ComponentName(app.pkg, app.activity)) ?: pm.getApplicationBanner(app.pkg)
    }.getOrNull()

    fun icon(app: AppEntry): Drawable? = runCatching {
        pm.getActivityIcon(ComponentName(app.pkg, app.activity))
    }.getOrNull()

    fun launch(app: AppEntry) = start(
        Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(app.pkg, app.activity))
            .addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
    )

    fun info(app: AppEntry) =
        start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.pkg, null)))

    fun uninstall(app: AppEntry) = start(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.pkg, null)))

    fun systemSettings() = start(Intent(Settings.ACTION_SETTINGS))

    private fun start(intent: Intent): Boolean =
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
}
