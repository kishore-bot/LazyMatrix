package bot.demo.xy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import bot.demo.xy.ui.GridScreen
import bot.demo.xy.ui.GridViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                val model: GridViewModel = viewModel()
                val state by model.state.collectAsStateWithLifecycle()
                Scaffold { padding ->
                    GridScreen(
                        state = state,
                        onSelect = model::select,
                        onResize = model::resize,
                        onJump = model::jump,
                        onJumpComplete = model::completeJump,
                        modifier = Modifier.padding(padding)
                    )
                }
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestMaximumRefreshRate()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) requestMaximumRefreshRate()
    }

    private fun requestMaximumRefreshRate() {
        val display = window.decorView.display ?: return
        val current = display.mode
        val maximum = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxOfOrNull { it.refreshRate } ?: return

        val attributes = window.attributes
        if (attributes.preferredRefreshRate != maximum) {
            attributes.preferredRefreshRate = maximum
            window.attributes = attributes
        }
    }
}
