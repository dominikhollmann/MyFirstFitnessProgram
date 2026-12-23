package de.myfirstfitness.training

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.Color

class MainActivity : ComponentActivity() {
    val launchScreen = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        launchScreen.value = intent.action
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) launchScreen.value = intent.action
        enableEdgeToEdge()
        setContent {
            val scheme = if (isSystemInDarkTheme()) darkColorScheme(
                primary=Color(0xFF96EAC0),onPrimary=Color(0xFF073429),
                background=Color(0xFF101918),surface=Color(0xFF1B2725),
                secondaryContainer=Color(0xFF254D40)
            ) else lightColorScheme(
                primary=Color(0xFF00674E),onPrimary=Color.White,
                background=Color(0xFFF4F7F5),surface=Color.White,
                secondaryContainer=Color(0xFFCCF3DE)
            )
            MaterialTheme(colorScheme=scheme) { TrainingHome() }
        }
    }
}
