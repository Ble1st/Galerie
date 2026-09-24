package de.ble1st.galerie.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import de.ble1st.galerie.GalerieApp
import de.ble1st.galerie.R
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.workDataOf
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Lädt Fotos/Videos per WebDAV hoch. Läuft als [CoroutineWorker] statt als eigener Foreground
 * Service (anders als [de.ble1st.dateimanager]s FileOperationService) – für "irgendwann
 * zuverlässig im Hintergrund erledigen, auch über App-Neustarts/Reboots hinweg" ist WorkManager
 * die von Google empfohlene Komponente: eingebaute Retries mit Backoff, Netzwerk-Constraint, und
 * die Warteschlange übersteht sowohl das Beenden der App als auch einen Geräteneustart.
 */
class UploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo = buildForegroundInfo(0, 1)

    override suspend fun doWork(): Result {
        val app = applicationContext as GalerieApp
        val config = app.credentialsStore.config.first()
        if (!config.isConfigured) return Result.failure()

        val client = runCatching { WebDavClient(config) }.getOrElse { return Result.failure() }

        val mode = inputData.getString(KEY_MODE) ?: MODE_SELECTED
        val uris: List<Uri> = if (mode == MODE_ALL) {
            app.mediaRepository.loadAll().map { it.uri }
        } else {
            (inputData.getStringArray(KEY_URIS) ?: emptyArray()).map { Uri.parse(it) }
        }
        if (uris.isEmpty()) return Result.success()

        setForeground(buildForegroundInfo(0, uris.size))

        var transientFailure = false
        var done = 0
        val locationStripFailures = mutableListOf<String>()
        for (uri in uris) {
            val item = app.mediaRepository.loadMetadata(uri)
            if (item == null) {
                done++
                continue
            }
            if (!app.uploadRecordStore.isUploaded(item.dedupeKey)) {
                // GPS-Tags werden – falls aktiviert – in eine Cache-Kopie gestrippt, bevor die
                // eigentlichen Bytes rausgehen; das Original in der Mediathek bleibt unverändert.
                val stripOutcome = if (config.stripLocationOnUpload) {
                    LocationStripper.stripToTempFile(applicationContext, uri, item.mimeType, applicationContext.cacheDir)
                } else {
                    null
                }

                if (stripOutcome is LocationStripper.StripOutcome.Failed) {
                    // Sicherheitsanforderung: bei aktivierter Standort-Entfernung darf NIE auf das
                    // unveränderte Original mit vollständigen GPS-Daten zurückgefallen werden.
                    // Diese Datei bleibt als "nicht hochgeladen" markiert statt ungeschützt
                    // hochzugehen; der Nutzer wird am Ende per Benachrichtigung gewarnt.
                    locationStripFailures += item.displayName
                } else {
                    val remotePath = UploadPathBuilder.remotePath(config.remoteFolder, item.displayName, item.dateAddedSeconds)
                    val remoteDir = remotePath.substringBeforeLast('/', "")
                    if (remoteDir.isNotEmpty()) client.ensureDirectory(remoteDir)

                    val strippedFile = (stripOutcome as? LocationStripper.StripOutcome.Stripped)?.file
                    try {
                        val uploadLength = strippedFile?.length() ?: item.sizeBytes
                        val result = client.upload(
                            path = remotePath,
                            mimeType = item.mimeType,
                            length = uploadLength,
                            openStream = {
                                if (strippedFile != null) {
                                    strippedFile.inputStream()
                                } else {
                                    applicationContext.contentResolver.openInputStream(uri)
                                        ?: throw java.io.IOException("Datei nicht mehr lesbar: $uri")
                                }
                            },
                            onProgress = { _, _ -> },
                        )
                        result.onSuccess { app.uploadRecordStore.markUploaded(item.dedupeKey, remotePath) }
                        result.onFailure { transientFailure = true }
                    } finally {
                        strippedFile?.delete()
                    }
                }
            }
            done++
            setProgress(workDataOf(KEY_PROGRESS_DONE to done, KEY_PROGRESS_TOTAL to uris.size))
            setForeground(buildForegroundInfo(done, uris.size))
        }

        if (locationStripFailures.isNotEmpty()) notifyLocationStripFailures(locationStripFailures)

        return if (transientFailure) Result.retry() else Result.success()
    }

    /** Warnt sichtbar, statt Uploads mit ungeprüften GPS-Daten unbemerkt verschwinden zu lassen. */
    private fun notifyLocationStripFailures(displayNames: List<String>) {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(WARNING_CHANNEL_ID, applicationContext.getString(R.string.upload_channel_warnings), NotificationManager.IMPORTANCE_HIGH),
            )
        }
        val text = if (displayNames.size == 1) {
            applicationContext.getString(R.string.upload_skipped_single, displayNames.first())
        } else {
            applicationContext.resources.getQuantityString(R.plurals.upload_skipped_multiple, displayNames.size, displayNames.size)
        }
        val notification = NotificationCompat.Builder(applicationContext, WARNING_CHANNEL_ID)
            .setContentTitle(applicationContext.getString(R.string.upload_skipped_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        manager.notify(WARNING_NOTIFICATION_ID, notification)
    }

    private fun buildForegroundInfo(done: Int, total: Int): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, applicationContext.getString(R.string.upload_channel_progress), NotificationManager.IMPORTANCE_LOW),
            )
        }
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle(applicationContext.getString(R.string.upload_progress_title))
            .setContentText(applicationContext.getString(R.string.upload_progress_text, done, total))
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setOngoing(true)
            .setProgress(total, done, false)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "galerie-uploads"
        private const val CHANNEL_ID = "webdav_upload"
        private const val NOTIFICATION_ID = 9101
        private const val WARNING_CHANNEL_ID = "webdav_upload_warning"
        private const val WARNING_NOTIFICATION_ID = 9102
        private const val KEY_URIS = "uris"
        private const val KEY_MODE = "mode"
        private const val MODE_SELECTED = "selected"
        private const val MODE_ALL = "all"
        const val KEY_PROGRESS_DONE = "progress_done"
        const val KEY_PROGRESS_TOTAL = "progress_total"

        private fun enqueue(context: Context, data: androidx.work.Data) {
            val request = OneTimeWorkRequestBuilder<UploadWorker>()
                .setInputData(data)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, WorkRequest.MIN_BACKOFF_MILLIS, TimeUnit.MILLISECONDS)
                .build()
            // APPEND statt REPLACE: mehrere Uploadanstöße reihen sich hintereinander ein, statt
            // parallel auf denselben WebDAV-Server loszulaufen.
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }

        fun enqueueSelected(context: Context, uris: List<Uri>) {
            enqueue(
                context,
                workDataOf(KEY_MODE to MODE_SELECTED, KEY_URIS to uris.map { it.toString() }.toTypedArray()),
            )
        }

        fun enqueueAll(context: Context) {
            enqueue(context, workDataOf(KEY_MODE to MODE_ALL))
        }
    }
}
