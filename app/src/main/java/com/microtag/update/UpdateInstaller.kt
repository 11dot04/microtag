package com.microtag.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Downloads the release APK and hands it to Android's installer. Android only installs an update signed with the same
 * key as the installed app, so a swapped file cannot replace TAG; the SHA-256 from the release is checked as well.
 */
object UpdateInstaller {
    sealed interface State {
        data object Idle : State
        data class Downloading(val percent: Int) : State
        data object Installing : State
        data object NeedsPermission : State
        data class Failed(val reason: String) : State
    }

    @Volatile private var running = false

    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Opens the system page where the person lets TAG install apps. */
    fun openInstallPermission(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** Runs on its own thread; [onState] is called from that thread. */
    fun start(context: Context, release: Release, onState: (State) -> Unit) {
        val app = context.applicationContext
        if (!canInstall(app)) { onState(State.NeedsPermission); return }
        if (running) return
        running = true
        Thread {
            try {
                val file = File(app.cacheDir, "update.apk")
                download(release, file, onState)
                if (release.sha256.isNotEmpty() && sha256(file) != release.sha256) {
                    file.delete()
                    onState(State.Failed("The download did not match the release. Nothing was installed."))
                    return@Thread
                }
                onState(State.Installing)
                install(app, file)
            } catch (e: Exception) {
                onState(State.Failed("Could not download the update. Check the connection and try again."))
            } finally {
                running = false
            }
        }.apply { name = "tag-update"; start() }
    }

    private fun download(release: Release, to: File, onState: (State) -> Unit) {
        var conn = URL(release.apkUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000; conn.readTimeout = 20_000; conn.instanceFollowRedirects = true
        try {
            if (conn.responseCode !in 200..299) throw java.io.IOException("HTTP ${conn.responseCode}")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.size
            conn.inputStream.use { input ->
                to.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L; var last = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); done += n
                        val pct = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
                        if (pct != last) { last = pct; onState(State.Downloading(pct)) }
                    }
                }
            }
        } finally { conn.disconnect() }
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { s -> val b = ByteArray(64 * 1024); while (true) { val n = s.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun install(app: Context, file: File) {
        val installer = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            file.inputStream().use { input -> session.openWrite("update.apk", 0, file.length()).use { out -> input.copyTo(out); session.fsync(out) } }
            val result = PendingIntent.getBroadcast(
                app, id, Intent(app, UpdateInstallReceiver::class.java).setPackage(app.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            session.commit(result.intentSender)
        }
    }
}

/** The installer reports back here: asks for the person's confirmation, or says it failed. */
class UpdateInstallReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { context.startActivity(it) }
            }
            else -> {} // Success replaces this process; a failure leaves the banner for another try.
        }
    }
}
