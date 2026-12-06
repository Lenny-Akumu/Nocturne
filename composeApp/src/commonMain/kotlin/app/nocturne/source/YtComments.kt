package app.nocturne.source

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.coroutines.launch

// YouTube comments via the WEB `next` endpoint (old commentThreadRenderer and new commentViewModel/entity layouts).

data class YtComment(
    val id: String,
    val author: String,
    val avatar: String?,
    val text: String,
    val time: String?,
    val likes: String?,
    val replies: String?,
    /** SoundCloud: where in the track it was left. */
    val atMs: Long? = null,
    val repliesToken: String? = null,
    val liked: Boolean = false,
    val likeAction: String? = null,
    val unlikeAction: String? = null,
    val replyParams: String? = null,
    val reply: Boolean = false,
)

data class CommentSort(val title: String, val token: String)

data class CommentsPage(
    val comments: List<YtComment>,
    val next: String?,
    val sorts: List<CommentSort> = emptyList(),
    val count: String? = null,
    /** Only there when signed in. */
    val createParams: String? = null,
)

class CommentsDisabledException : Exception("Comments are turned off")

// First page; falls back to the track's music video when the audio-only (ATV) video has no comments.
suspend fun InnerTube.comments(videoId: String): CommentsPage {
    val token = commentsToken(videoId)
        ?: runCatching { musicVideoId(videoId) }.getOrNull()?.takeIf { it != videoId }?.let { commentsToken(it) }
        ?: throw CommentsDisabledException()
    return commentsPage(token)
}

// Next page, or a re-sorted first page for a [CommentSort.token].
suspend fun InnerTube.commentsPage(token: String): CommentsPage = parseComments(webNext(mapOf("continuation" to JsonPrimitive(token))))

/** Comments from the most watched upload of the song when the track itself has them off. */
// all candidates at once: one at a time didn't fit the time limit on a slow connection
suspend fun InnerTube.commentsBySearch(query: String, skip: Set<String>): CommentsPage = kotlinx.coroutines.coroutineScope {
    val ids = webVideoSearch(query).filter { it !in skip }.take(6)
    val found = kotlinx.coroutines.channels.Channel<CommentsPage?>(ids.size)
    val jobs = ids.map { id ->
        launch {
            val page = runCatching { commentsToken(id)?.let { commentsPage(it) } }.getOrNull()
            found.send(page?.takeIf { it.comments.isNotEmpty() })
        }
    }
    try {
        repeat(ids.size) { found.receive()?.let { return@coroutineScope it } }
        throw CommentsDisabledException()
    } finally {
        jobs.forEach { it.cancel() }
    }
}

private suspend fun InnerTube.commentsToken(videoId: String): String? {
    val root = webNext(mapOf("videoId" to JsonPrimitive(videoId)))
    fun JsonElement?.token() = this?.findAll("continuationCommand")?.firstNotNullOfOrNull { it.path("token").str }
    root.findAll("itemSectionRenderer").firstOrNull { it.path("sectionIdentifier").str == "comment-item-section" }.token()?.let { return it }
    return root.findAll("engagementPanelSectionListRenderer")
        .firstOrNull { it.path("panelIdentifier").str == "engagement-panel-comments-section" }
        .path("content").token()
}

private class Entities(root: JsonElement) {
    val comments = HashMap<String, JsonElement>()
    val surfaces = HashMap<String, JsonElement>()
    val states = HashMap<String, JsonElement>()

    init {
        for (ms in root.findAll("mutations")) for (m in ms.arr.orEmpty()) {
            val p = m.path("payload") ?: continue
            fun put(map: HashMap<String, JsonElement>, v: JsonElement) {
                m.path("entityKey").str?.let { map[it] = v }
                v.path("key").str?.let { map[it] = v }
            }
            p.path("commentEntityPayload")?.let { put(comments, it) }
            p.path("engagementToolbarSurfaceEntityPayload")?.let { put(surfaces, it) }
            p.path("engagementToolbarStateEntityPayload")?.let { put(states, it) }
        }
    }
}

private fun JsonElement?.action(): String? = this?.findAll("performCommentActionEndpoint")?.firstNotNullOfOrNull { it.path("action").str }
private fun JsonElement?.first(key: String): String? = this?.findAll(key)?.firstNotNullOfOrNull { it.str }

internal fun parseComments(root: JsonElement): CommentsPage {
    root.path("error")?.let { throw IllegalStateException(it.path("message").str ?: "Request failed") }
    val e = Entities(root)
    val out = mutableListOf<YtComment>()
    var next: String? = null
    for (items in root.findAll("continuationItems")) {
        val list = items.arr ?: continue
        for (item in list) {
            item.path("commentThreadRenderer")?.let { th -> parseThread(th, e)?.let(out::add) }
            item.path("commentViewModel")?.let { vm -> fromVm(vm.path("commentViewModel") ?: vm, e, null)?.let { out += it.copy(reply = true) } }
            item.path("commentRenderer")?.let { c -> fromRenderer(c, null)?.let { out += it.copy(reply = true) } }
            item.path("continuationItemRenderer")?.let { c ->
                next = c.path("continuationEndpoint", "continuationCommand", "token").str
                    ?: c.path("button", "buttonRenderer", "command", "continuationCommand", "token").str ?: next
            }
        }
    }
    if (out.isEmpty()) e.comments.values.distinct().filter { (it.path("properties", "replyLevel").num ?: 0L) == 0L }.mapNotNullTo(out) { fromPayload(it, false) }
    val sorts = root.findAll("sortFilterSubMenuRenderer").firstOrNull().path("subMenuItems").arr?.mapNotNull { s ->
        val title = s.path("title").str ?: return@mapNotNull null
        val token = s.path("serviceEndpoint", "continuationCommand", "token").str
            ?: s.path("continuation", "reloadContinuationData", "continuation").str ?: return@mapNotNull null
        CommentSort(title, token)
    }.orEmpty()
    val header = root.findAll("commentsHeaderRenderer").firstOrNull()
    val count = header.path("countText").runsText() ?: header.path("commentsCount").runsText()
    return CommentsPage(out.distinctBy { it.id }, next, sorts, count, root.first("createCommentParams"))
}

private fun parseThread(th: JsonElement, e: Entities): YtComment? {
    val replies = th.path("replies")?.findAll("continuationCommand")?.firstNotNullOfOrNull { it.path("token").str }
    th.path("commentViewModel", "commentViewModel")?.let { return fromVm(it, e, replies) }
    return fromRenderer(th.path("comment", "commentRenderer") ?: return null, replies)
}

private fun fromVm(vm: JsonElement, e: Entities, replies: String?): YtComment? {
    val p = vm.path("commentKey").str?.let { e.comments[it] } ?: return null
    val surface = vm.path("toolbarSurfaceKey").str?.let { e.surfaces[it] }
    val liked = vm.path("toolbarStateKey").str?.let { e.states[it] }.path("likeState").str == "TOOLBAR_LIKE_STATE_LIKED"
    return fromPayload(p, liked)?.copy(
        repliesToken = replies,
        likeAction = surface.path("likeCommand").action(),
        unlikeAction = surface.path("unlikeCommand").action(),
        replyParams = surface.path("replyCommand").first("createReplyParams"),
    )
}

private fun fromRenderer(c: JsonElement, replies: String?): YtComment? {
    val like = c.path("actionButtons", "commentActionButtonsRenderer", "likeButton", "toggleButtonRenderer")
    return YtComment(
        id = c.path("commentId").str ?: return null,
        author = c.path("authorText").runsText().orEmpty(),
        avatar = c.path("authorThumbnail", "thumbnails").arr?.lastOrNull().path("url").str,
        text = c.path("contentText").runsText().orEmpty(),
        time = c.path("publishedTimeText").runsText(),
        likes = c.path("voteCount").runsText()?.trim()?.takeIf { it.isNotEmpty() && it != "0" },
        replies = c.path("replyCount").num?.takeIf { it > 0 }?.toString(),
        repliesToken = replies,
        liked = c.path("isLiked").toString() == "true" || like.path("isToggled").toString() == "true",
        likeAction = like.path("defaultServiceEndpoint").action(),
        unlikeAction = like.path("toggledServiceEndpoint").action(),
        replyParams = c.path("actionButtons").first("createReplyParams"),
    )
}

private fun fromPayload(p: JsonElement, liked: Boolean): YtComment? {
    val props = p.path("properties")
    fun count(v: String?) = v?.trim()?.takeIf { it.isNotEmpty() && it != "0" }
    return YtComment(
        id = props.path("commentId").str ?: p.path("key").str ?: return null,
        author = p.path("author", "displayName").str.orEmpty(),
        avatar = p.path("author", "avatarThumbnailUrl").str ?: p.path("avatar", "image", "sources", 0, "url").str,
        text = props.path("content", "content").str.orEmpty(),
        time = props.path("publishedTime").str,
        likes = count(p.path("toolbar", if (liked) "likeCountLiked" else "likeCountNotliked").str ?: p.path("toolbar", "likeCountNotliked").str),
        replies = count(p.path("toolbar", "replyCount").str),
        liked = liked,
    )
}

// signed-in actions, on the user's own account

suspend fun InnerTube.likeComment(c: YtComment, like: Boolean) {
    val action = (if (like) c.likeAction else c.unlikeAction) ?: throw IllegalStateException(app.nocturne.i18n.t("Sign in to YouTube to like comments"))
    checkAction(webPost("comment/perform_comment_action", mapOf("actions" to JsonArray(listOf(JsonPrimitive(action))))))
}

/** Posts a comment, or a reply when [replyParams] is set; returns it as YouTube shows it, if it says. */
suspend fun InnerTube.postComment(text: String, createParams: String?, replyParams: String?): YtComment? {
    val root = if (replyParams != null) webPost("comment/create_comment_reply", mapOf("commentText" to JsonPrimitive(text), "createReplyParams" to JsonPrimitive(replyParams)))
    else webPost("comment/create_comment", mapOf("commentText" to JsonPrimitive(text), "createCommentParams" to JsonPrimitive(createParams ?: throw IllegalStateException(app.nocturne.i18n.t("Sign in to YouTube to comment")))))
    checkAction(root)
    val e = Entities(root)
    return root.findAll("commentThreadRenderer").firstNotNullOfOrNull { parseThread(it, e) }
        ?: root.findAll("commentViewModel").firstNotNullOfOrNull { fromVm(it.path("commentViewModel") ?: it, e, null) }
        ?: root.findAll("commentRenderer").firstNotNullOfOrNull { fromRenderer(it, null) }
}

private fun checkAction(root: JsonElement) {
    root.path("error")?.let { throw IllegalStateException(it.path("message").str ?: "YouTube refused") }
    if (root.findAll("status").any { it.str == "STATUS_FAILED" }) throw IllegalStateException(root.findAll("feedbackText").firstOrNull().runsText() ?: "YouTube refused")
}
