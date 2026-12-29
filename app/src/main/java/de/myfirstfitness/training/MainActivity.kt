package de.myfirstfitness.training

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class MainActivity : ComponentActivity() {
    val launchScreen = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        launchScreen.value = intent.action
    }

    override fun onStart() {
        super.onStart()
        queueDrive()
        queueGarmin()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) launchScreen.value = intent.action
        getSystemService(android.app.NotificationManager::class.java).deleteNotificationChannel("watch-instructions")
        enableEdgeToEdge()
        setContent { TrainerTheme() }
    }
}
