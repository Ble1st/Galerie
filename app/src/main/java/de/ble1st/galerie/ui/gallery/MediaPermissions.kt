package de.ble1st.galerie.ui.gallery

import android.Manifest
import android.os.Build

/** Getrennt von der Compose-Logik in [GalleryScreen], damit sich "welche Rechte fragen wir ab,
 * und was bedeutet die Antwort" ohne Instrumentierung testen lässt (reine String-/Map-Logik,
 * keine echten Permission-Checks). */
internal object MediaPermissions {

    fun requiredPermissions(sdkInt: Int): Array<String> = when {
        sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
        sdkInt >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
        )
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun stateFrom(sdkInt: Int, granted: Map<String, Boolean>): MediaPermissionState {
        val fullGranted = if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            granted[Manifest.permission.READ_MEDIA_IMAGES] == true &&
                granted[Manifest.permission.READ_MEDIA_VIDEO] == true
        } else {
            granted[Manifest.permission.READ_EXTERNAL_STORAGE] == true
        }
        if (fullGranted) return MediaPermissionState.FULL

        val partialGranted = sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            granted[Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED] == true
        if (partialGranted) return MediaPermissionState.PARTIAL

        return MediaPermissionState.DENIED
    }
}
