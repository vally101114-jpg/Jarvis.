package com.jarvis.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.core.view.WindowInsetsControllerCompat
import com.jarvis.app.core.model.ModelDownloadCallback
import com.jarvis.app.core.model.ModelDownloader
import com.jarvis.app.core.model.DownloadState

/**
 * Keep startup fast: the UI must not wait for the optional on-device model download.
 * If the model is missing, download it in the background while the app is usable.
 */
class SplashActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowInsetsControllerCompat(window, window.decorView)
            .isAppearanceLightStatusBars = false

        // Launch the actual app immediately. Model availability is optional at startup.
        launchMain()

        // Start the default tool model download in the background, without blocking the UI.
        val downloader = ModelDownloader(applicationContext)
        if (!downloader.isDownloaded) {
            downloader.download(callback = object : ModelDownloadCallback {
                override fun onProgress(state: DownloadState) {
                    // Intentionally no splash UI updates; the app is already open.
                }

                override fun onComplete(file: java.io.File?) {
                    // LocalBackend will discover the model on the next app launch.
                }
            })
        }
    }

    private fun launchMain() {
        startActivity(Intent(this, MainActivity::class.java))
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }
}
