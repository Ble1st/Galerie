package de.ble1st.galerie.data

import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

/** Getrennt von [WebDavClient], damit sich das Parsen einer WebDAV-Multistatus-Antwort (RFC 4918)
 * ohne Netzwerk/OkHttp in einem reinen JVM-Test prüfen lässt. Liest Tags unabhängig vom
 * Namespace-Präfix (`D:`, `d:`, kein Präfix – je nach Server unterschiedlich), da nur der lokale
 * Elementname ("href", "collection", …) verglichen wird. */
internal object WebDavXml {
    fun parseMultistatus(xml: String): List<WebDavEntry> {
        if (xml.isBlank()) return emptyList()
        val document = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            // XXE-Härtung: die Antwort kommt vom in den Einstellungen konfigurierten WebDAV-Server,
            // aber ein kompromittierter oder böswilliger Server könnte sonst über eine eingebettete
            // DOCTYPE/DTD lokale Dateien auslesen oder SSRF auslösen. Deshalb werden DOCTYPEs und
            // externe Entities/DTDs komplett verboten.
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            isXIncludeAware = false
            isExpandEntityReferences = false
        }.newDocumentBuilder().parse(xml.byteInputStream())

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
