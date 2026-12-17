package de.ble1st.galerie.data

import org.w3c.dom.Element
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/** Getrennt von [WebDavClient], damit sich das Parsen einer WebDAV-Multistatus-Antwort (RFC 4918)
 * ohne Netzwerk/OkHttp in einem reinen JVM-Test prüfen lässt. Liest Tags unabhängig vom
 * Namespace-Präfix (`D:`, `d:`, kein Präfix – je nach Server unterschiedlich), da nur der lokale
 * Elementname ("href", "collection", …) verglichen wird. */
internal object WebDavXml {
    /**
     * XXE-Härtung: die Antwort kommt vom in den Einstellungen konfigurierten WebDAV-Server, aber
     * ein kompromittierter oder böswilliger Server könnte sonst über eine eingebettete DOCTYPE/DTD
     * lokale Dateien auslesen oder SSRF auslösen. Deshalb werden DOCTYPEs und externe
     * Entities/DTDs verboten, soweit der Parser es kann.
     *
     * Jedes Feature wird EINZELN und best-effort gesetzt: Androids eingebauter DOM-Parser
     * (org.apache.harmony.xml.parsers.DocumentBuilderFactoryImpl) kennt nur "namespaces" und
     * "validation" und wirft für alle anderen eine ParserConfigurationException. Die frühere
     * Fassung setzte die Features direkt – auf der JVM (Unit-Tests) lief das, auf dem Gerät brach
     * damit JEDE Remote-Auflistung ab. Androids Parser löst externe Entities ohnehin nicht auf,
     * dort fehlt durch das Überspringen also kein Schutz. Gleiches Muster wie CalDavXml im
     * Kalender-Projekt.
     */
    internal fun hardenedFactory(factory: DocumentBuilderFactory = DocumentBuilderFactory.newInstance()): DocumentBuilderFactory =
        factory.apply {
            isNamespaceAware = true
            runCatching { isXIncludeAware = false }
            runCatching { isExpandEntityReferences = false }
            // Die http://-Literale sind Feature-Namen der Parser-API, keine abgerufenen URLs – hier
            // wird nichts unverschlüsselt übertragen (NOSONAR, kotlin:S5332).
            trySetFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            trySetFeature("http://apache.org/xml/features/disallow-doctype-decl", true) // NOSONAR
            trySetFeature("http://xml.org/sax/features/external-general-entities", false) // NOSONAR
            trySetFeature("http://xml.org/sax/features/external-parameter-entities", false) // NOSONAR
            trySetFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) // NOSONAR
        }

    /** Ein vom Parser nicht unterstütztes Feature darf die übrigen Härtungen nicht verhindern. */
    private fun DocumentBuilderFactory.trySetFeature(name: String, value: Boolean) {
        try {
            setFeature(name, value)
        } catch (_: Exception) {
            // Feature vom Parser nicht unterstützt (Android-Standardparser) – die übrigen bleiben aktiv.
        }
    }

    fun parseMultistatus(xml: String): List<WebDavEntry> {
        if (xml.isBlank()) return emptyList()
        val document = hardenedFactory().newDocumentBuilder().parse(xml.byteInputStream())

        val responses = document.getElementsByTagNameNS("*", "response")
        val entries = mutableListOf<WebDavEntry>()
        // Depth:1-Antworten führen die angefragte Ressource selbst immer als ERSTEN <response>-
        // Eintrag (RFC 4918 macht dazu keine feste Vorgabe, aber jeder gängige Server – inklusive
        // des eigenen WebDavServer aus dem Dateimanager-Projekt – hält sich daran), daher wird
        // Index 0 übersprungen statt anhand des Namens zu raten.
        for (i in 1 until responses.length) {
            val responseEl = responses.item(i) as Element
            val href = responseEl.getElementsByTagNameNS("*", "href").item(0)?.textContent ?: continue
            val decodedHref = java.net.URLDecoder.decode(href, "UTF-8")
            val name = decodedHref.trimEnd('/').substringAfterLast('/')
            if (name.isBlank()) continue

            val isCollection = responseEl.getElementsByTagNameNS("*", "collection").length > 0
            val sizeText = responseEl.getElementsByTagNameNS("*", "getcontentlength").item(0)?.textContent
            val lastModified = responseEl.getElementsByTagNameNS("*", "getlastmodified").item(0)?.textContent

            entries += WebDavEntry(
                name = name,
                path = decodedHref,
                isDirectory = isCollection,
                sizeBytes = sizeText?.toLongOrNull() ?: 0L,
                lastModified = lastModified,
            )
        }
        return entries
    }
}
