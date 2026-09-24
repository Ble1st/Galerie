package de.ble1st.galerie

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import de.ble1st.galerie.ui.nav.AppNavHost
import de.ble1st.galerie.ui.theme.GalerieTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // FLAG_SECURE hält private Fotos aus der Übersicht der zuletzt genutzten Apps sowie aus
        // Screenshots/Bildschirmaufnahmen heraus. Nur in Release-Builds, damit Debug-Builds weiter
        // Screenshots für UI-Checks erlauben (siehe SECURITY_NOTICE_FLAG_SECURE.txt) – so kann das
        // Wiedereinschalten vor dem Release nicht mehr vergessen werden.
        if (!BuildConfig.DEBUG) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }
        enableEdgeToEdge()
        setContent {
            GalerieTheme {
                AppNavHost()
            }
        }
    }
}
