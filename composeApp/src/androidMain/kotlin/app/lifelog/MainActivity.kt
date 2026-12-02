package app.lifelog

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

class MainActivity : ComponentActivity() {
    private var interactionSignal by mutableIntStateOf(0)
    private var backgroundLockSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LifelogApp(
                platformContext = this@MainActivity,
                interactionSignal = interactionSignal,
                backgroundLockSignal = backgroundLockSignal
            )
        }
    }

    /** Refresh vault inactivity deadline for foreground user input. */
    override fun onUserInteraction() {
        super.onUserInteraction()
        interactionSignal++
    }

    /** Lock before the Activity becomes hidden, including app switching and screen lock. */
    override fun onStop() {
        backgroundLockSignal++
        super.onStop()
    }
}
