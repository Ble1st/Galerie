package de.ble1st.galerie.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.ParserConfigurationException

class WebDavXmlTest {

    @Test
    fun `parseMultistatus liest Ordner und Datei mit Praefix D`() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <D:multistatus xmlns:D="DAV:">
              <D:response>
                <D:href>/Galerie/</D:href>
                <D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat>
              </D:response>
              <D:response>
                <D:href>/Galerie/2026/</D:href>
                <D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat>
              </D:response>
              <D:response>
                <D:href>/Galerie/foto.jpg</D:href>
                <D:propstat><D:prop>
                  <D:resourcetype/>
                  <D:getcontentlength>12345</D:getcontentlength>
                  <D:getlastmodified>Tue, 15 Sep 2026 10:00:00 GMT</D:getlastmodified>
                </D:prop></D:propstat>
              </D:response>
            </D:multistatus>
        """.trimIndent()

        val entries = WebDavXml.parseMultistatus(xml)

        assertEquals(2, entries.size) // die erste <response> (der Ordner selbst) wird übersprungen
        val folder = entries.first { it.name == "2026" }
        assertTrue(folder.isDirectory)
        val file = entries.first { it.name == "foto.jpg" }
        assertEquals(false, file.isDirectory)
        assertEquals(12345L, file.sizeBytes)
    }

    @Test
    fun `parseMultistatus funktioniert ohne Namespace-Praefix`() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <multistatus xmlns="DAV:">
              <response>
                <href>/Galerie/</href>
                <propstat><prop><resourcetype><collection/></resourcetype></prop></propstat>
              </response>
              <response>
                <href>/Galerie/video.mp4</href>
                <propstat><prop>
                  <resourcetype/>
                  <getcontentlength>999</getcontentlength>
                </prop></propstat>
              </response>
            </multistatus>
        """.trimIndent()

        val entries = WebDavXml.parseMultistatus(xml)

        assertEquals(1, entries.size)
        assertEquals("video.mp4", entries.first().name)
        assertEquals(999L, entries.first().sizeBytes)
    }

    @Test
    fun `parseMultistatus dekodiert URL-kodierte Dateinamen`() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <D:multistatus xmlns:D="DAV:">
              <D:response><D:href>/Galerie/</D:href><D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat></D:response>
              <D:response>
                <D:href>/Galerie/Bild%20mit%20Leerzeichen.jpg</D:href>
                <D:propstat><D:prop><D:resourcetype/><D:getcontentlength>1</D:getcontentlength></D:prop></D:propstat>
              </D:response>
            </D:multistatus>
        """.trimIndent()

        val entries = WebDavXml.parseMultistatus(xml)

        assertEquals("Bild mit Leerzeichen.jpg", entries.first().name)
    }

    @Test
    fun `parseMultistatus liefert leere Liste fuer leeren String`() {
        assertTrue(WebDavXml.parseMultistatus("").isEmpty())
    }

    @Test(expected = Exception::class)
    fun `parseMultistatus lehnt eine eingebettete DOCTYPE-Deklaration ab (XXE-Haertung)`() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <!DOCTYPE multistatus [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
            <D:multistatus xmlns:D="DAV:">
              <D:response><D:href>/Galerie/&xxe;</D:href></D:response>
            </D:multistatus>
        """.trimIndent()

        WebDavXml.parseMultistatus(xml)
    }

    /**
     * Bildet Androids eingebauten DOM-Parser nach: kennt nur die Standard-Features und wirft für
     * jedes andere Feature (disallow-doctype-decl, secure-processing, …) eine
     * ParserConfigurationException, ebenso für XInclude. Genau daran scheiterte die Remote-Liste
     * früher auf dem Gerät, während die JVM-Tests grün waren.
     */
    private class AndroidLikeFactory : DocumentBuilderFactory() {
        private val delegate = DocumentBuilderFactory.newInstance()
        var rejectedFeatures = 0

        override fun newDocumentBuilder(): DocumentBuilder {
            delegate.isNamespaceAware = isNamespaceAware
            return delegate.newDocumentBuilder()
        }
        override fun setAttribute(name: String?, value: Any?) = throw IllegalArgumentException(name)
        override fun getAttribute(name: String?): Any = throw IllegalArgumentException(name)
        override fun setFeature(name: String?, value: Boolean) {
            rejectedFeatures++
            throw ParserConfigurationException(name)
        }
        override fun getFeature(name: String?): Boolean = throw ParserConfigurationException(name)
        override fun setXIncludeAware(state: Boolean) = throw UnsupportedOperationException("XInclude")
    }

    @Test
    fun `haertung wirft nicht, wenn der Parser die Features nicht kennt`() {
        val factory = AndroidLikeFactory()

        val hardened = WebDavXml.hardenedFactory(factory)

        assertTrue(hardened.isNamespaceAware)
        assertEquals(5, factory.rejectedFeatures) // alle einzeln versucht, keiner hat abgebrochen
        val doc = hardened.newDocumentBuilder().parse("<D:multistatus xmlns:D=\"DAV:\"/>".byteInputStream())
        assertEquals("multistatus", doc.documentElement.localName)
    }

    @Test
    fun `DOCTYPE wird auf einem Parser mit Feature-Unterstuetzung abgelehnt`() {
        val xml = """
            <?xml version="1.0"?>
            <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <D:multistatus xmlns:D="DAV:"><D:response><D:href>&xxe;</D:href></D:response></D:multistatus>
        """.trimIndent()
        try {
            WebDavXml.parseMultistatus(xml)
            fail("DOCTYPE hätte abgelehnt werden müssen")
        } catch (_: org.xml.sax.SAXParseException) {
            // erwartet
        }
    }
}
