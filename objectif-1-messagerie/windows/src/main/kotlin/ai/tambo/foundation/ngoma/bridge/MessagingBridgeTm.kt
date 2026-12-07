package ai.tambo.foundation.ngoma.bridge

import ai.tambo.foundation.ngoma.models.ConversationModel
import ai.tambo.foundation.ngoma.models.MessageModel
import ai.tambo.foundation.ngoma.models.ReactionModel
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

// Implementation TModeler de MessagingBridge : conversations, messages, reactions.
// Regle metier : seul l'auteur d'un message peut le modifier ou le supprimer.
class MessagingBridgeTm(private val account: AccountBridge) : MessagingBridge {

    private val convs = MutableStateFlow<List<Conversation>>(emptyList())
    override val conversations: StateFlow<List<Conversation>> = convs

    private val perConversation = ConcurrentHashMap<Long, MutableStateFlow<List<Message>>>()
    private val lastMessages = ConcurrentHashMap<Long, Message>()

    init {
        refreshConversations()
    }

    private fun me(): Long? = account.user.value?.id?.toLong()

    private fun flow(id: Long): MutableStateFlow<List<Message>> =
        perConversation.getOrPut(id) {
            MutableStateFlow<List<Message>>(emptyList()).also { refreshMessages(id) }
        }

    private fun refreshConversations() {
        TGate.data {
            try {
                val rows = ConversationModel.tms.all()
                for (c in rows) {
                    val cid = c._id_
                    val msgs = MessageModel.tms.build { filter(it.conversation eq c).order(+it._id) }
                    val last = msgs.lastOrNull { !it.deleted_ }
                    if (last != null) lastMessages[cid] = last.toMessage(emptyMap()) else lastMessages.remove(cid)
                }
                convs.value = rows.map { it.toConversation() }
            } catch (e: Throwable) {
                e.printStackTrace()
            }
        }
    }

    private fun refreshMessages(conversationId: Long) {
        TGate.data {
            try {
                val conv = ConversationModel.tms.build { filter(it._id eq conversationId) }.firstOrNull()
                val list: List<Message> = if (conv == null) {
                    emptyList()
                } else {
                    MessageModel.tms.build { filter(it.conversation eq conv).order(+it._id) }.map { m ->
                        val counts = ReactionModel.tms.build { filter(it.message eq m) }
                            .groupingBy { r -> r.emoji_ }.eachCount()
                        m.toMessage(counts)
                    }
                }
                perConversation[conversationId]?.value = list
                val last = list.lastOrNull { !it.deleted }
                if (last != null) lastMessages[conversationId] = last else lastMessages.remove(conversationId)
            } catch (e: Throwable) {
                e.printStackTrace()
            }
        }
    }

    private fun conversationOf(m: MessageModel): Long =
        if (m.conversation.available()) m.conversation_._id_ else 0L

    private fun isAuthor(m: MessageModel, meId: Long): Boolean =
        m.author.available() && m.author_._id_ == meId

    override fun messages(conversationId: Long): StateFlow<List<Message>> = flow(conversationId)

    override fun lastMessage(conversationId: Long): Message? = lastMessages[conversationId]

    override fun send(conversationId: Long, text: String, replyToId: Long?) {
        val meId = me() ?: return
        val clean = text.trim()
        if (clean.isEmpty()) return
        TGate.data {
            try {
                val conv = ConversationModel.tms.build { filter(it._id eq conversationId) }.firstOrNull()
                val author = UserModel.tms.build { filter(it._id eq meId) }.firstOrNull()
                if (conv != null && author != null) {
                    val m = MessageModel()
                    m.conversation_ = conv
                    m.author_ = author
                    if (replyToId != null) {
                        val parent = MessageModel.tms.build { filter(it._id eq replyToId) }.firstOrNull()
                        if (parent != null) m.replyTo_ = parent
                    }
                    m.text_ = clean
                    m.time_ = nowAsLocalDateTime()
                    m.save()
                }
            } catch (e: Throwable) {
                e.printStackTrace()
            }
        }
        refreshMessages(conversationId)
        refreshConversations()
    }

    override fun edit(messageId: Long, text: String) {
        val meId = me() ?: return
        val clean = text.trim()
        if (clean.isEmpty()) return
        TGate.data {
            try {
                val m = MessageModel.tms.build { filter(it._id eq messageId) }.firstOrNull()
                if (m != null && isAuthor(m, meId)) {
                    m.text_ = clean
                    m.edited_ = true
                    m.update()
                    refreshMessages(conversationOf(m))
                    refreshConversations()
                }
            } catch (e: Throwable) {
                e.printStackTrace()
            }
        }
    }

    override fun delete(messageId: Long) {
        val meId = me() ?: return
        TGate.data {
            try {
                val m = MessageModel.tms.build { filter(it._id eq messageId) }.firstOrNull()
                if (m != null && isAuthor(m, meId)) {
                    m.deleted_ = true
                    m.text_ = ""
                    m.update()
                    refreshMessages(conversationOf(m))
                    refreshConversations()
                }
            } catch (e: Throwable) {
                e.printStackTrace()
            }
        }
    }


    // Reaction : un clic ajoute ma reaction, un second clic la retire.
    override fun react(messageId: Long, emoji: String) {
        val meId = me()
        println("REACT demande : message=$messageId emoji=$emoji utilisateur=$meId")
        if (meId == null) return
        TGate.data {
            try {
                val m = MessageModel.tms.build { filter(it._id eq messageId) }.firstOrNull()
                val u = UserModel.tms.build { filter(it._id eq meId) }.firstOrNull()
                println("REACT message trouve=${m != null} utilisateur trouve=${u != null}")
                if (m != null && u != null) {
                    val onMessage = ReactionModel.tms.build { filter(it.message eq m) }
                    println("REACT reactions sur ce message : ${onMessage.size}")
                    val existing = onMessage
                        .firstOrNull { r -> r.emoji_ == emoji && r.user.available() && r.user_._id_ == meId }
                    println("REACT la mienne existe deja : ${existing != null}")
                    if (existing != null) {
                        existing.delete()
                        println("REACT supprimee")
                    } else {
                        val r = ReactionModel()
                        r.message_ = m
                        r.user_ = u
                        r.emoji_ = emoji
                        r.save()
                        println("REACT ajoutee")
                    }
                    refreshMessages(conversationOf(m))
                }
            } catch (e: Throwable) {
                println("REACT erreur : $e")
                e.printStackTrace()
            }
        }
    }
    private fun updateConversation(id: Long, change: (ConversationModel) -> Unit) {
        println("CONV demande : id=$id")
        TGate.data {
            try {
                val c = ConversationModel.tms.build { filter(it._id eq id) }.firstOrNull()
                println("CONV trouvee=${c != null}")
                if (c != null) {
                    change(c)
                    c.update()
                    println("CONV apres : epinglee=${c.pinned_} archivee=${c.archived_} sourdine=${c.muted_}")
                }
                refreshConversations()
            } catch (e: Throwable) {
                println("CONV erreur : $e")
                e.printStackTrace()
            }
        }
    }

    override fun markRead(conversationId: Long) = updateConversation(conversationId) { it.unread_ = 0L }
    override fun setPinned(conversationId: Long, value: Boolean) = updateConversation(conversationId) { it.pinned_ = value }
    override fun setMuted(conversationId: Long, value: Boolean) = updateConversation(conversationId) { it.muted_ = value }
    override fun setArchived(conversationId: Long, value: Boolean) = updateConversation(conversationId) { it.archived_ = value }

    override fun createConversation(title: String): Long {
        val result = CompletableDeferred<Long>()
        TGate.data {
            try {
                val c = ConversationModel()
                c.title_ = title.trim().ifBlank { "Nouvelle conversation" }
                c.save()
                result.complete(ConversationModel.tms.all().maxOf { it._id_ })
            } catch (e: Throwable) {
                result.completeExceptionally(e)
            }
        }
        val id = runCatching { runBlocking { withTimeout(5_000) { result.await() } } }.getOrDefault(0L)
        refreshConversations()
        return id
    }
}

private fun ConversationModel.toConversation(): Conversation =
    Conversation(
        id = _id_, title = title_, unread = unread_.toInt(),
        pinned = pinned_, muted = muted_, archived = archived_,
    )

private fun MessageModel.toMessage(reactions: Map<String, Int>): Message =
    Message(
        id = _id_,
        conversationId = if (conversation.available()) conversation_._id_ else 0L,
        authorId = if (author.available()) author_._id_.toInt() else 0,
        text = text_,
        time = toMillis(time_),
        replyToId = if (replyTo.available()) replyTo_._id_ else null,
        edited = edited_,
        deleted = deleted_,
        reactions = reactions,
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