package app.nocturne.source

import app.nocturne.model.AudioQuality
import app.nocturne.model.CollectionRef
import app.nocturne.model.SearchFilter
import app.nocturne.model.Source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async

/** Quick start: NewPipe (and its HTTP client) is built off the main thread; calls wait for it. */
@OptIn(ExperimentalCoroutinesApi::class)
class BackgroundNewPipe(scope: CoroutineScope, language: String, country: String) : NewPipeBackend {
    private val real = scope.async(Dispatchers.Default) { createNewPipeBackend().also { it.init(language, country) } }

    private suspend fun b() = real.await()

    override fun init(language: String, country: String) {
        if (real.isCompleted) runCatching { real.getCompleted().init(language, country) }
        else real.invokeOnCompletion { if (it == null) runCatching { real.getCompleted().init(language, country) } }
    }

    override suspend fun search(source: Source, query: String, filter: SearchFilter) = b().search(source, query, filter)
    override suspend fun stream(source: Source, url: String, quality: AudioQuality) = b().stream(source, url, quality)
    override suspend fun track(source: Source, url: String) = b().track(source, url)
    override suspend fun playlist(source: Source, url: String, ref: CollectionRef?) = b().playlist(source, url, ref)
    override suspend fun channel(source: Source, url: String, ref: CollectionRef?) = b().channel(source, url, ref)
    override suspend fun related(source: Source, url: String) = b().related(source, url)
    override suspend fun charts(source: Source) = b().charts(source)
    override suspend fun soundcloudClientId() = b().soundcloudClientId()
    override suspend fun videoStream(source: Source, url: String, maxHeight: Int) = b().videoStream(source, url, maxHeight)
    override suspend fun comments(videoId: String, token: String?) = b().comments(videoId, token)
}
