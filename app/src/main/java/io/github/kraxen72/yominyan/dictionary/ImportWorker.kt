package io.github.kraxen72.yominyan.dictionary

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.kraxen72.yominyan.MainActivity
import io.github.kraxen72.yominyan.R
import io.github.kraxen72.yominyan.yominyan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/** Imports one dictionary file in the background, with its progress in a notification. */
class ImportWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    private val title = titleOf(tags)

    override suspend fun doWork(): Result {
        val file = File(inputData.getString(FILE)!!)
        val languages = Languages(inputData.getString(SOURCE_LANGUAGE)!!, inputData.getString(TARGET_LANGUAGE)!!)

        val result = try {
            // two imports at once would only compete for the processor and the storage
            onlyOne.withLock { import(file, languages) }
            Result.success()
        } catch (cancelled: CancellationException) {
            // Android may also stop the work to continue it later, and then needs the file again;
            // before Android 12 the reason is unknown, so the file stays
            val cancelledByUser = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                stopReason == WorkInfo.STOP_REASON_CANCELLED_BY_APP
            if (!isStopped || cancelledByUser) file.delete()
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Cannot import $title", error)
            val (kind, detail) = ImportError.of(error)
            Result.failure(workDataOf(ERROR_KIND to kind.name, ERROR_DETAIL to detail))
        }
        file.delete()
        return result
    }

    private suspend fun import(file: File, languages: Languages) = coroutineScope {
        val progress = MutableStateFlow(0f)
        val reports = launch {
            progress.collectLatest { value ->
                setProgress(workDataOf(PROGRESS to value))
                showNotification(value)
            }
        }
        applicationContext.yominyan.dictionaries.import(DictionaryArchive(file), languages) { progress.value = it }
        reports.cancel()
    }

    private suspend fun showNotification(progress: Float) {
        try {
            setForeground(foregroundInfo(progress))
        } catch (error: IllegalStateException) {
            if (error is CancellationException) throw error
            // Android refuses this when the work resumes in the background; the import runs regardless
            Log.i(TAG, "No notification for the import", error)
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(0f)

    private fun foregroundInfo(progress: Float): ForegroundInfo {
        val notification = createNotification(progress)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotification(progress: Float): Notification {
        val context = applicationContext
        val channel = NotificationChannel(CHANNEL, context.getString(R.string.import_channel), NotificationManager.IMPORTANCE_LOW)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)

        val percent = (progress * 100).toInt()
        val finishing = progress >= 1f
        val text = if (finishing) context.getString(R.string.import_finishing) else context.getString(R.string.import_reading, percent)
        val openApp = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val cancel = WorkManager.getInstance(context).createCancelPendingIntent(id)

        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_cat)
            .setContentTitle(title)
            .setContentText(text)
            .setProgress(100, percent, finishing)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp)
            .addAction(0, context.getString(R.string.action_cancel), cancel)
            .build()
    }

    companion object {
        const val TAG = "dictionary-import"
        const val TITLE_TAG = "title:"
        const val FILE_TAG = "file:"

        const val FILE = "file"
        const val SOURCE_LANGUAGE = "source"
        const val TARGET_LANGUAGE = "target"
        private const val PROGRESS = "progress"
        private const val ERROR_KIND = "error"
        private const val ERROR_DETAIL = "detail"

        private const val CHANNEL = "import"
        private const val NOTIFICATION_ID = 1

        private val onlyOne = Mutex()

        /** What to show for a worker; null when it is done or was cancelled. */
        fun statusOf(work: WorkInfo): ImportStatus? {
            val progress = work.progress.getFloat(PROGRESS, -1f)
            val state = when (work.state) {
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> ImportStatus.State.Waiting
                WorkInfo.State.RUNNING -> when {
                    progress < 0f -> ImportStatus.State.Waiting
                    progress < 1f -> ImportStatus.State.Reading(progress)
                    else -> ImportStatus.State.Finishing
                }
                WorkInfo.State.FAILED -> {
                    val kind = ImportError.Kind.entries.find { it.name == work.outputData.getString(ERROR_KIND) }
                    ImportStatus.State.Failed(ImportError(kind ?: ImportError.Kind.Other, work.outputData.getString(ERROR_DETAIL).orEmpty()))
                }
                WorkInfo.State.SUCCEEDED, WorkInfo.State.CANCELLED -> return null
            }
            return ImportStatus(work.id, titleOf(work.tags), state)
        }

        private fun titleOf(tags: Set<String>): String =
            tags.firstOrNull { it.startsWith(TITLE_TAG) }?.removePrefix(TITLE_TAG).orEmpty()
    }
}
