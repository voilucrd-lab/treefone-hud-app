package dev.treefone.hud

import android.content.Context
import android.webkit.CookieManager
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

data class NoticeCheckResult(
    val hasNew: Boolean,
    val latestId: Long,
    val latestBody: String
)

class NoticeWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val prefs = AppPrefs(applicationContext)
        if (!prefs.bgNotify) return Result.success()

        checkOnce(applicationContext, emitNotification = true)
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "treefone_notice_poller"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val req = PeriodicWorkRequestBuilder<NoticeWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
        }

        suspend fun checkOnce(context: Context, emitNotification: Boolean): NoticeCheckResult? =
            withContext(Dispatchers.IO) {
                try {
                    val url = URL("${BuildConfig.BASE_URL}/api/notices")
                    val cookie = try {
                        CookieManager.getInstance().getCookie(BuildConfig.BASE_URL)
                    } catch (_: Throwable) {
                        null
                    }
                    if (cookie.isNullOrBlank()) return@withContext null

                    val conn = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 8000
                        readTimeout = 8000
                        setRequestProperty("Cookie", cookie)
                        setRequestProperty("Accept", "application/json")
                    }

                    val code = conn.responseCode
                    if (code != 200) {
                        conn.disconnect()
                        return@withContext null
                    }

                    val raw = conn.inputStream.bufferedReader().use { it.readText() }
                    conn.disconnect()

                    val arr = JSONArray(raw)
                    if (arr.length() == 0) return@withContext NoticeCheckResult(false, 0L, "")

                    val first = arr.getJSONObject(0)
                    val latestId = first.optLong("id", 0L)
                    val latestBody = first.optString("body", "").trim()
                    if (latestId <= 0L) return@withContext null

                    val prefs = AppPrefs(context)
                    val prevId = prefs.lastNoticeId
                    prefs.lastNoticeBody = latestBody

                    val isNew = prevId > 0L && latestId > prevId
                    if (latestId > prevId) {
                        prefs.lastNoticeId = latestId
                    }

                    if (isNew && emitNotification && latestBody.isNotBlank()) {
                        NoticeNotifier.showNotice(context, latestId, latestBody)
                    }

                    NoticeCheckResult(isNew, latestId, latestBody)
                } catch (_: Throwable) {
                    null
                }
            }
    }
}
