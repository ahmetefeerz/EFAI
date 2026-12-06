package app.efai

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.efai.domain.scene.IntroPolicy

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val app = application as EfAiApplication
        // A fresh launch is an opening; a restored/recreated screen is not (it resumes quietly).
        if (savedInstanceState == null) app.newOpening()
        setContent { EfAiRoot(app) }
    }

    override fun onStart() {
        super.onStart()
        val app = application as EfAiApplication
        val since = app.backgroundSinceMs
        if (since >= 0 && IntroPolicy.isReopen(SystemClock.uptimeMillis() - since)) app.newOpening()
        app.backgroundSinceMs = -1L
        app.services.voiceReplies.foreground = true
    }

    override fun onStop() {
        super.onStop()
        val app = application as EfAiApplication
        app.introSound.stop()
        // Never keep talking from the background.
        if (!isChangingConfigurations) { app.services.voiceReplies.foreground = false; app.services.speaker.stop() }
        if (!isChangingConfigurations) app.backgroundSinceMs = SystemClock.uptimeMillis()
    }

    override fun onResume() {
        super.onResume()
        (application as EfAiApplication).coordinator.onResume()
        (application as EfAiApplication).services.connection.refresh()
    }
}
