package de.ble1st.galerie.ui.gallery

import android.Manifest
import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaPermissionsTest {

    @Test
    fun `requiredPermissions auf Android 14+ enthaelt auch die Teilauswahl-Berechtigung`() {
        val permissions = MediaPermissions.requiredPermissions(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        assertEquals(
            setOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            ),
            permissions.toSet(),
        )
    }

    @Test
    fun `requiredPermissions auf Android 13 ohne Teilauswahl-Berechtigung`() {
        val permissions = MediaPermissions.requiredPermissions(Build.VERSION_CODES.TIRAMISU)
        assertEquals(
            setOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO),
            permissions.toSet(),
        )
    }

    @Test
    fun `requiredPermissions vor Android 13 nutzt READ_EXTERNAL_STORAGE`() {
        val permissions = MediaPermissions.requiredPermissions(Build.VERSION_CODES.R)
        assertEquals(setOf(Manifest.permission.READ_EXTERNAL_STORAGE), permissions.toSet())
    }

    @Test
    fun `stateFrom erkennt vollen Zugriff`() {
        val state = MediaPermissions.stateFrom(
            Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            mapOf(
                Manifest.permission.READ_MEDIA_IMAGES to true,
                Manifest.permission.READ_MEDIA_VIDEO to true,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED to false,
            ),
        )
        assertEquals(MediaPermissionState.FULL, state)
    }

    @Test
    fun `stateFrom erkennt Teilzugriff nur auf Android 14+`() {
        val state = MediaPermissions.stateFrom(
            Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            mapOf(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED to true),
        )
        assertEquals(MediaPermissionState.PARTIAL, state)
    }

    @Test
    fun `stateFrom liefert DENIED wenn nichts gewaehrt wurde`() {
        val state = MediaPermissions.stateFrom(Build.VERSION_CODES.TIRAMISU, emptyMap())
        assertEquals(MediaPermissionState.DENIED, state)
    }

    @Test
    fun `stateFrom vor Android 13 prueft nur READ_EXTERNAL_STORAGE`() {
        val state = MediaPermissions.stateFrom(
            Build.VERSION_CODES.R,
            mapOf(Manifest.permission.READ_EXTERNAL_STORAGE to true),
        )
        assertEquals(MediaPermissionState.FULL, state)
    }
}
