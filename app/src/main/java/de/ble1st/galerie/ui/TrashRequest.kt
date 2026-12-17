package de.ble1st.galerie.ui

import de.ble1st.galerie.R
import android.app.Activity
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources

/**
 * Verschiebt Medien über den Systemdialog in den Papierkorb des MediaStore (Android 11+). Das
 * System fragt selbst nach Bestätigung und bewahrt die Dateien 30 Tage auf; die App braucht dafür
 * keine Schreibrechte. Vor Android 11 gibt es keinen gleichwertig sicheren Weg ohne zusätzliche
 * Berechtigungen – dort liefert die Funktion `null` und die UI blendet „Löschen“ aus.
 */
@Composable
fun rememberTrashLauncher(onTrashed: () -> Unit): ((List<Uri>) -> Unit)? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    val context = LocalContext.current
    val resources = LocalResources.current
    val currentOnTrashed = rememberUpdatedState(onTrashed)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) currentOnTrashed.value()
    }
    return { uris ->
        if (uris.isNotEmpty()) {
            try {
                val pendingIntent = MediaStore.createTrashRequest(context.contentResolver, uris, true)
                launcher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
            } catch (e: IllegalArgumentException) {
                Toast.makeText(context, resources.getString(R.string.trash_failed, e.message.orEmpty()), Toast.LENGTH_LONG).show()
            } catch (e: IllegalStateException) {
                Toast.makeText(context, resources.getString(R.string.trash_failed, e.message.orEmpty()), Toast.LENGTH_LONG).show()
            }
        }
    }
}
