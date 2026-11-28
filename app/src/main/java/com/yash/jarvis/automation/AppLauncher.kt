package com.yash.jarvis.automation

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import com.yash.jarvis.router.ActionResult

class AppLauncher(private val context: Context) {

    @Volatile private var cache: List<AppMatcher.AppEntry>? = null

    fun installedApps(refresh: Boolean = false): List<AppMatcher.AppEntry> {
        cache?.takeIf { !refresh }?.let { return it }
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val list = pm.queryIntentActivities(intent, 0).map {
            AppMatcher.AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName)
        }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
        cache = list
        return list
    }

    /** Returns the label of the app opened, used for follow-up context. */
    fun open(spokenName: String): ActionResult {
        val q = AppMatcher.normalize(spokenName)
        // System destinations that are not normal launcher entries on every phone
        when (q) {
            "settings", "setting", "सेटिंग्स", "phone settings" ->
                return start(Intent(Settings.ACTION_SETTINGS), "Settings")
            "camera", "कैमरा" ->
                return start(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "Camera")
            "phone", "dialer", "dial pad", "dialpad" ->
                return start(Intent(Intent.ACTION_DIAL), "Phone")
        }
        val entry = AppMatcher.match(spokenName, installedApps())
            ?: AppMatcher.match(spokenName, installedApps(refresh = true))
            ?: return ActionResult(false, "I couldn't find an app called \"$spokenName\" on this phone.")
        val launch = context.packageManager.getLaunchIntentForPackage(entry.packageName)
            ?: return ActionResult(false, "${entry.label} is installed but can't be launched.")
        return start(launch, entry.label, entry.packageName)
    }

    fun openUrl(url: String, label: String = "the link", packageName: String? = null): ActionResult {
        val safe = if (url.startsWith("http://") || url.startsWith("https://")) url else "https://$url"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safe))
        if (packageName != null && isInstalled(packageName)) intent.setPackage(packageName)
        return start(intent, label)
    }

    fun youtubeSearch(query: String): ActionResult {
        val uri = "https://www.youtube.com/results?search_query=" + Uri.encode(query)
        val r = openUrl(uri, "YouTube", "com.google.android.youtube")
        return if (r.success) ActionResult(true, "Searching YouTube for $query.", mapOf("app" to "YouTube"))
        else r
    }

    fun webSearch(query: String): ActionResult {
        val uri = "https://www.google.com/search?q=" + Uri.encode(query)
        val r = openUrl(uri, "Chrome", "com.android.chrome")
        return if (r.success) ActionResult(true, "Searching the web for $query.", mapOf("app" to "Chrome")) else r
    }

    fun goHomeFallback(): ActionResult =
        start(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), "the home screen")
            .let { if (it.success) ActionResult(true, "Going home.") else it }

    fun isInstalled(pkg: String): Boolean = runCatching {
        context.packageManager.getPackageInfo(pkg, 0); true
    }.getOrDefault(false)

    private fun start(intent: Intent, label: String, pkg: String? = null): ActionResult = try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        ActionResult(true, "Opening $label.", mapOf("app" to label, "package" to pkg))
    } catch (e: ActivityNotFoundException) {
        ActionResult(false, "No app on this phone can open $label.")
    } catch (e: SecurityException) {
        ActionResult(false, "Android blocked opening $label from the background. Enable JARVIS Phone Control (accessibility) so I can launch apps while you're in another app.")
    }
}
