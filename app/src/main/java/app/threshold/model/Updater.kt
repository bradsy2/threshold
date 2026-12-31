package app.threshold.model

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object Release {
    const val REPO = "bradsy2/threshold"
    /** Stable direct link: what Downloader by AFTVnews (or any browser) should open. */
    const val APK_URL = "https://github.com/$REPO/releases/latest/download/Threshold.apk"
    /** Permanent Downloader short code: the digits of your aftv.news link. The link never contains a build number, so it stays valid for every future version. */
    const val DL_CODE = ""
    const val API = "https://api.github.com/repos/$REPO/releases/tags/latest"
}

class UpdateInfo(val build: Int, val notes: String)

/** Checks the GitHub release, downloads the APK and hands it to the system installer. */
object Updater {
    /** HTTP status of the last update check: 200 ok, 404 repository is private or release missing, -1 no connection. */
    @Volatile var lastCode = 0

    fun installedBuild(ctx: Context): Long =
        PackageInfoCompat.getLongVersionCode(ctx.packageManager.getPackageInfo(ctx.packageName, 0))

    /** The release is named "Threshold build N"; null if unreachable (offline or private repository). */
    fun latest(): UpdateInfo? = try {
        lastCode = 0
        val c = URL(Release.API).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "Threshold")
        lastCode = c.responseCode
        val o = JSONObject(c.inputStream.bufferedReader().readText())
        c.disconnect()
        val n = Regex("(\\d+)").find(o.optString("name"))?.value?.toIntOrNull()
        if (n == null) null else UpdateInfo(n, o.optString("body"))
    } catch (e: Exception) { if (lastCode == 0) lastCode = -1; null }

    fun download(ctx: Context, progress: (Int) -> Unit): File? = try {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        val out = File(dir, "Threshold.apk")
        val c = URL(Release.APK_URL).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 20_000; c.instanceFollowRedirects = true
        val total = c.contentLengthLong
        c.inputStream.use { ins ->
            out.outputStream().use { os ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    os.write(buf, 0, n)
                    done += n
                    if (total > 0) progress((done * 100 / total).toInt())
                }
            }
        }
        c.disconnect()
        out
    } catch (e: Exception) { null }

    /** HTTP status of the public APK link for an anonymous client (what Downloader sees); -1 if unreachable. */
    fun checkLink(): Int = try {
        val c = URL(Release.APK_URL).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000; c.instanceFollowRedirects = true
        c.setRequestProperty("Range", "bytes=0-0"); c.setRequestProperty("User-Agent", "Threshold")
        val code = c.responseCode
        c.disconnect()
        code
    } catch (e: Exception) { -1 }

    fun canInstall(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()

    fun allowIntent(ctx: Context) =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))

    fun install(ctx: Context, f: File) {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
