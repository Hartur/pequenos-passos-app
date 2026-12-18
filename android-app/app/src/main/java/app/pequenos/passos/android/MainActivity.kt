package app.pequenos.passos.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.pequenos.passos.android.ui.PequenosPassosApp
import app.pequenos.passos.android.ui.theme.PequenosPassosTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PequenosPassosTheme {
                PequenosPassosApp((application as PequenosPassosApplication).container)
            }
        }
    }
}
