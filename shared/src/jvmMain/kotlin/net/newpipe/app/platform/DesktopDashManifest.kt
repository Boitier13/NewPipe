/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.platform

import co.touchlab.kermit.Logger
import java.io.StringReader
import java.io.StringWriter
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubeProgressiveDashManifestCreator
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.Stream
import org.schabi.newpipe.extractor.stream.VideoStream
import org.w3c.dom.Element
import org.xml.sax.InputSource

/**
 * Builds a single DASH manifest holding a YouTube video-only stream and its audio stream.
 *
 * Playing video and audio as two separate inputs (VLC's input-slave) lets the two clocks drift
 * apart, which shows up as audio cut-outs and stalls. With one manifest, VLC's adaptive
 * streaming module downloads both in small segments and keeps them in sync, the same approach
 * the Android app takes with ExoPlayer.
 */
object DesktopDashManifest {


    /** Returns the combined manifest, or null if either stream can't be described as DASH. */
    fun build(video: VideoStream, audio: AudioStream, durationSeconds: Long): String? {
        if (!isSupported(video) || !isSupported(audio)) return null
        val videoItag = video.itagItem ?: return null
        val audioItag = audio.itagItem ?: return null
        return runCatching {
            val videoMpd = YoutubeProgressiveDashManifestCreator.fromProgressiveStreamingUrl(
                video.content, videoItag, durationSeconds
            )
            val audioMpd = YoutubeProgressiveDashManifestCreator.fromProgressiveStreamingUrl(
                audio.content, audioItag, durationSeconds
            )
            merge(videoMpd, audioMpd)
        }.onFailure {
            Logger.w(it) { "Could not build DASH manifest; falling back to separate streams" }
        }.getOrNull()
    }

    private fun isSupported(stream: Stream): Boolean =
        stream.isUrl && stream.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP

    /** Moves the audio manifest's AdaptationSet into the video manifest's Period. */
    private fun merge(videoMpd: String, audioMpd: String): String {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        val builder = factory.newDocumentBuilder()
        val videoDoc = builder.parse(InputSource(StringReader(videoMpd)))
        val audioDoc = builder.parse(InputSource(StringReader(audioMpd)))

        val period = videoDoc.getElementsByTagNameNS("*", "Period").item(0) as? Element
            ?: error("video manifest has no Period")
        val audioSet = audioDoc.getElementsByTagNameNS("*", "AdaptationSet").item(0) as? Element
            ?: error("audio manifest has no AdaptationSet")

        val imported = videoDoc.importNode(audioSet, true) as Element
        imported.setAttribute("id", "1")
        period.appendChild(imported)

        val transformer = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
        }
        return StringWriter().also {
            transformer.transform(DOMSource(videoDoc), StreamResult(it))
        }.toString()
    }
}
