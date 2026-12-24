package com.financio.app.data.local

import android.content.Context
import androidx.work.WorkManager
import com.financio.app.backup.AutoBackupManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * "Alle gegevens wissen": empties every table, deletes the auto-backup snapshot and clears the settings
 * (including the encrypted planned items, home value and person rules), then ends the app process so
 * no in-memory state survives. The next launch is a fresh install. Files the user exported themselves
 * live outside the app and are not touched.
 */
class DataWiper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: FinancioDatabase,
    private val autoBackupManager: AutoBackupManager,
) {
    suspend fun wipeAndExit() {
        withContext(Dispatchers.IO) {
            WorkManager.getInstance(context).cancelAllWork()
            database.clearAllTables()
            autoBackupManager.deleteSnapshot()
            context.getSharedPreferences("financio_settings", Context.MODE_PRIVATE).edit().clear().commit()
        }
        android.os.Process.killProcess(android.os.Process.myPid())
    }
}
