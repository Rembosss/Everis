package org.everis.app

import android.app.Application
import androidx.work.Configuration

/**
 * WorkManager is initialised on first use instead of by App Startup on the main thread at every
 * process start. Workers, boot receivers and the scheduler call WorkManager.getInstance(), which
 * initialises it from this configuration when needed.
 */
class EverisApplication : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()
}
