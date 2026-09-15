package de.ble1st.galerie

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.video.VideoFrameDecoder
import de.ble1st.galerie.data.MediaRepository
import de.ble1st.galerie.data.UploadRecordStore
import de.ble1st.galerie.data.WebDavCredentialsStore

class GalerieApp : Application(), SingletonImageLoader.Factory {
    val mediaRepository by lazy { MediaRepository(this) }
    val credentialsStore by lazy { WebDavCredentialsStore(this) }
    val uploadRecordStore by lazy { UploadRecordStore(this) }

    /** Registriert den Video-Frame-Decoder, damit Coil auch für Video-URIs aus dem MediaStore ein
     * Vorschaubild (erstes Frame) erzeugen kann statt nur für Bilder. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(VideoFrameDecoder.Factory()) }
            .build()
}
