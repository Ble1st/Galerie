package de.ble1st.galerie

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import de.ble1st.galerie.ui.nav.AppNavHost
import de.ble1st.galerie.ui.theme.GalerieTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GalerieTheme {
                AppNavHost()
            }
        }
    }
}
