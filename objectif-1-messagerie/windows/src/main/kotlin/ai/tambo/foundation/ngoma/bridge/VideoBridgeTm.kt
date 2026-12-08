package ai.tambo.foundation.ngoma.bridge

import ai.tambo.foundation.ngoma.models.CommentLikeModel
import ai.tambo.foundation.ngoma.models.CommentModel
import ai.tambo.foundation.ngoma.models.PostLikeModel
import ai.tambo.foundation.ngoma.models.PostModel
import ai.tambo.foundation.ngoma.models.UserModel
import ai.tambo.tmodeler.field.operation.*
import ai.tambo.tmodeler.ms.ext.*
import ai.tambo.tmodeler.scheduler.TGate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentHashMap

// Implementation TModeler de VideoBridge : publications, likes, commentaires, reponses.
// Regle metier : seul l'auteur d'une publication ou d'un commentaire peut le modifier ou le supprimer.
class VideoBridgeTm(private val account: AccountBridge) : VideoBridge {

    private val feed = MutableStateFlow<List<Post>>(emptyList())
    override val posts: StateFlow<List<Post>> = feed

    private val perPost = ConcurrentHashMap<Long, MutableStateFlow<List<PostComment>>>()

    init {
        refreshPosts()
    }

    private fun me(): Long? = account.user.value?.id?.toLong()

    private fun refreshPosts() {
        TGate.data {
            try {
                val likesByPost = HashMap<Long, MutableSet<Int>>()
                for (l in PostLikeModel.tms.all()) {
                    if (l.post.available() && l.user.available()) {
                        likesByPost.getOrPut(l.post_._id_) { HashSet() }.add(l.user_._id_.toInt())
                    }
                }
                val rows = PostModel.tms.all().sortedByDescending { it._id_ }
                for (r in rows) {
                    val has = r.author.available()
                    val aid = if (has) r.author_._id_ else -1L
                    println("VIDEO fil : publication=${r._id_} auteurDispo=$has auteurId=$aid moi=${me()}")
                }
                feed.value = rows.map { it.toPost(likesByPost[it._id_] ?: emptySet()) }
            } catch (e: Throwable) {
                println("VIDEO refreshPosts erreur : $e")
                e.printStackTrace()
            }
        }
    }

    private fun refreshComments(postId: Long) {
        TGate.data {
            try {
                val p = PostModel.tms.build { filter(it._id eq postId) }.firstOrNull()
                val list: List<PostComment> = if (p == null) {
                    emptyList()
                } else {
                    val likesByComment = HashMap<Long, MutableSet<Int>>()
                    for (l in CommentLikeModel.tms.all()) {
                        if (l.comment.available() && l.user.available()) {
                            likesByComment.getOrPut(l.comment_._id_) { HashSet() }.add(l.user_._id_.toInt())
                        }
                    }
                    CommentModel.tms.build { filter(it.post eq p).order(+it._id) }
                        .map { c -> c.toComment(likesByComment[c._id_] ?: emptySet()) }
                }
                perPost[postId]?.value = list
            } catch (e: Throwable) {
                e.printStackTrace()
            }
        }
    }

    private fun flowOf(postId: Long): MutableStateFlow<List<PostComment>> =
        perPost.getOrPut(postId) {
            MutableStateFlow<List<PostComment>>(emptyList()).also { refreshComments(postId) }
        }

    override fun comments(postId: Long): StateFlow<List<PostComment>> = flowOf(postId)

    override fun publish(caption: String, mediaPath: String?): Post {
        val meId = me()
        val clean = caption.trim()
        val media = mediaPath ?: ""
        println("VIDEO publish demande : legende=[$clean] media=[$media] utilisateur=$meId")
        val placeholder = Post(0L, meId?.toInt() ?: 0, clean, media, System.currentTimeMillis())
        if (meId == null) return placeholder
        val result = CompletableDeferred<Post>()
        TGate.data {
            try {
                val author = UserModel.tms.build { filter(it._id eq meId) }.firstOrNull()
                println("VIDEO auteur trouve=${author != null}")
                if (author == null) {
                    result.complete(placeholder)
                } else {
                    val p = PostModel()
                    p.author_ = author
                    p.caption_ = clean
                    p.mediaPath_ = media
                    p.time_ = nowAsLocalDateTime()
                    p.save()
                    println("VIDEO apres save : publications en base=${PostModel.tms.all().size}")
                    val saved = PostModel.tms.all().maxByOrNull { it._id_ }
                    result.complete(saved?.toPost(emptySet()) ?: placeholder)
                    refreshPosts()
                }
            } catch (e: Throwable) {
                println("VIDEO publish erreur : $e")
                e.printStackTrace()
                result.complete(placeholder)
            }
        }
        val out = runCatching { runBlocking { withTimeout(5_000) { result.await() } } }
        println("VIDEO publish resultat : ${out.exceptionOrNull() ?: "ok"}")
        return out.getOrDefault(placeholder)
    }
    override fun editPost(postId: Long, caption: String) {
        val meId = me() ?: return
        TGate.data {
            try {
                val p = PostModel.tms.build { filter(it._id eq postId) }.firstOrNull()
                if (p != null && p.author.available() && p.author_._id_ == meId) {
                    p.caption_ = caption.trim()
                    p.edited_ = true
                    p.update()
                    refreshPosts()
                }
            } catch (e: Throwable) {
                e.printStackTrace()
            }
        }
    }

    override fun removePost(postId: Long) {
        val meId = me()
        println("VIDEO removePost demande : publication=$postId utilisateur=$meId")
        if (meId == null) return
        TGate.data {
            try {
                val p = PostModel.tms.build { filter(it._id eq postId) }.firstOrNull()
                val authorId = if (p != null && p.author.available()) p.author_._id_ else -1L
                println("VIDEO publication trouvee=${p != null} auteur=$authorId moi=$meId")
                if (p != null && authorId == meId) {
                    for (c in CommentModel.tms.build { filter(it.post eq p) }) {
                        for (cl in CommentLikeModel.tms.build { filter(it.comment eq c) }) cl.delete()
                        c.delete()
                    }
                    println("VIDEO commentaires supprimes")
                    for (l in PostLikeModel.tms.build { filter(it.post eq p) }) l.delete()
                    println("VIDEO likes supprimes")
                    p.delete()
                    println("VIDEO publication supprimee")
                    refreshPosts()
                    perPost[postId]?.value = emptyList()
                }
            } catch (e: Throwable) {
                println("VIDEO removePost erreur : $e")
                e.printStackTrace()
            }
        }
    }
    // J'aime : un clic ajoute mon like, un second clic le retire.
    override fun toggleLike(postId: Long) {
        val meId = me() ?: return
        TGate.data {
            try {
                val p = PostModel.tms.build { filter(it._id eq postId) }.firstOrNull()
                val u = UserModel.tms.build { filter(it._id eq meId) }.firstOrNull()
                if (p != null && u != null) {
                    val mine = PostLikeModel.tms.build { filter(it.post eq p) }
                        .filter { l -> l.user.available() && l.user_._id_ == meId }
                    println("LIKE publication=$postId les_miens=${mine.size}")
                    if (mine.isNotEmpty()) {
                        for (l in mine) l.delete()
                    } else {
                        val l = PostLikeModel()
                        l.post_ = p
                        l.user_ = u
                        l.save()
                    }
                    refreshPosts()
                }
            } catch (e: Throwable) {
                println("LIKE erreur : $e")
                e.printStackTrace()
            }
        }
    }

    override fun addComment(postId: Long, text: String, parentId: Long?) {
        val meId = me() ?: return
        val clean = text.trim()
        if (clean.isEmpty()) return
        TGate.data {
            try {
                val p = PostModel.tms.build { filter(it._id eq postId) }.firstOrNull()
                val u = UserModel.tms.build { filter(it._id eq meId) }.firstOrNull()
                if (p != null && u != null) {
                    val c = CommentModel()
                    c.post_ = p
                    c.author_ = u
                    if (parentId != null) {
                        val parent = CommentModel.tms.build { filter(it._id eq parentId) }.firstOrNull()
                        if (parent != null) c.parent_ = parent
                    }
                    c.text_ = clean
                    c.time_ = nowAsLocalDateTime()
                    c.save()
                }
            } catch (e: Throwable) {
                e.printStackTrace()
            }
        }
        refreshComments(postId)
    }

    private fun postOf(c: CommentModel): Long =
        if (c.post.available()) c.post_._id_ else 0L

    override fun editComment(commentId: Long, text: String) {
        val meId = me() ?: return
        val clean = text.trim()
        if (clean.isEmpty()) return
        TGate.data {
            try {
                val c = CommentModel.tms.build { filter(it._id eq commentId) }.firstOrNull()
                if (c != null && c.author.available() && c.author_._id_ == meId) {
                    c.text_ = clean
                    c.edited_ = true
                    c.update()
                    refreshComments(postOf(c))
                }
            } catch (e: Throwable) {
                e.printStackTrace()
            }
        }
    }

    override fun removeComment(commentId: Long) {
        val meId = me()
        println("VIDEO removeComment demande : commentaire=$commentId utilisateur=$meId")
        if (meId == null) return
        TGate.data {
            try {
                val c = CommentModel.tms.build { filter(it._id eq commentId) }.firstOrNull()
                val authorId = if (c != null && c.author.available()) c.author_._id_ else -1L
                println("VIDEO commentaire trouve=${c != null} auteur=$authorId moi=$meId")
                if (c != null && authorId == meId) {
                    c.deleted_ = true
                    c.text_ = ""
                    c.update()
                    println("VIDEO commentaire marque supprime")
                    refreshComments(postOf(c))
                }
            } catch (e: Throwable) {
                println("VIDEO removeComment erreur : $e")
                e.printStackTrace()
            }
        }
    }
    override fun toggleCommentLike(commentId: Long) {
        val meId = me() ?: return
        TGate.data {
            try {
                val c = CommentModel.tms.build { filter(it._id eq commentId) }.firstOrNull()
                val u = UserModel.tms.build { filter(it._id eq meId) }.firstOrNull()
                if (c != null && u != null) {
                    val mine = CommentLikeModel.tms.build { filter(it.comment eq c) }
                        .filter { l -> l.user.available() && l.user_._id_ == meId }
                    println("LIKE commentaire=$commentId les_miens=${mine.size}")
                    if (mine.isNotEmpty()) {
                        for (l in mine) l.delete()
                    } else {
                        val l = CommentLikeModel()
                        l.comment_ = c
                        l.user_ = u
                        l.save()
                    }
                    refreshComments(postOf(c))
                }
            } catch (e: Throwable) {
                println("LIKE erreur : $e")
                e.printStackTrace()
            }
        }
    }
}

private fun PostModel.toPost(likes: Set<Int>): Post =
    Post(
        id = _id_,
        authorId = if (author.available()) author_._id_.toInt() else 0,
        caption = caption_,
        mediaPath = mediaPath_,
        time = toMillis(time_),
        edited = edited_,
        likes = likes,
    )

private fun CommentModel.toComment(likes: Set<Int>): PostComment =
    PostComment(
        id = _id_,
        postId = if (post.available()) post_._id_ else 0L,
        authorId = if (author.available()) author_._id_.toInt() else 0,
        text = text_,
        time = toMillis(time_),
        parentId = if (parent.available()) parent_._id_ else null,
        edited = edited_,
        deleted = deleted_,
        likes = likes,
    )

private fun toMillis(value: kotlinx.datetime.LocalDateTime): Long =
    runCatching {
        java.time.LocalDateTime.parse(value.toString())
            .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    }.getOrDefault(0L)

private fun nowAsLocalDateTime(): kotlinx.datetime.LocalDateTime =
    kotlinx.datetime.LocalDateTime.parse(
        java.time.LocalDateTime.now()
            .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"))
    )