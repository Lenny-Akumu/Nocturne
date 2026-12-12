package app.nocturne.source

import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper

/** The User-Agent to fetch a stream link with. */
object StreamAgent {
    /**
     * NewPipe gets YouTube links as the visionOS app; googlevideo refuses them (403) to a different client,
     * so they're fetched with that app's agent, as NewPipe's own player does.
     */
    fun forUrl(url: String): String = runCatching {
        if ("googlevideo.com" in url && YoutubeParsingHelper.isVisionOsStreamingUrl(url)) YoutubeParsingHelper.getVisionOsUserAgent(null) else null
    }.getOrNull() ?: InnerTube.USER_AGENT
}
