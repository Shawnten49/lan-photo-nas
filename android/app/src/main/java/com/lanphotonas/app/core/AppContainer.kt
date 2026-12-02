package com.lanphotonas.app.core

import android.content.Context
import androidx.work.WorkManager
import com.lanphotonas.app.ChunkedUploader
import com.lanphotonas.app.LocalMediaScanner
import com.lanphotonas.app.MediaDownloader
import com.lanphotonas.app.data.LocalMediaDatabase
import com.lanphotonas.app.network.BackendApi
import com.lanphotonas.app.network.AuthStore
import com.lanphotonas.app.network.ConnectionManager
import com.lanphotonas.app.network.ServerLicenseManager
import com.lanphotonas.app.i18n.LocalizationManager
import com.lanphotonas.app.i18n.RuntimeI18n
import com.lanphotonas.app.upload.UploadScheduler
import com.lanphotonas.app.upload.UploadManager

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val localization: LocalizationManager = LocalizationManager(appContext)
    val authStore: AuthStore = AuthStore(appContext)
    val connectionManager: ConnectionManager = ConnectionManager(appContext)
    val database: LocalMediaDatabase = LocalMediaDatabase.getInstance(appContext)
    val api: BackendApi = BackendApi(
        appContext.contentResolver,
        authStore,
        connectionManager,
    )
    val serverLicenseManager: ServerLicenseManager = ServerLicenseManager(api)
    val mediaDownloader: MediaDownloader = MediaDownloader(appContext)
    val scanner: LocalMediaScanner =
        LocalMediaScanner(
            appContext,
            api,
            database.localMediaDao(),
            database.ignoredMediaDao(),
        )
    val uploader: ChunkedUploader = ChunkedUploader(api)
    val workManager: WorkManager = WorkManager.getInstance(appContext)
    val uploadScheduler: UploadScheduler =
        UploadScheduler(appContext, authStore, workManager)
    val uploadManager: UploadManager = UploadManager(
        context = appContext,
        workManager = workManager,
        dao = database.localMediaDao(),
        ignoredDao = database.ignoredMediaDao(),
        scheduler = uploadScheduler,
        api = api,
    )

    init {
        RuntimeI18n.attach(localization)
        connectionManager.start()
    }
}

