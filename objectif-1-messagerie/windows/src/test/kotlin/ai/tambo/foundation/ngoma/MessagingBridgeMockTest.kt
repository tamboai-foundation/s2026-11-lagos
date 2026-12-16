package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.bridge.MessagingBridgeMock
import ai.tambo.foundation.ngoma.bridge.User
import ai.tambo.foundation.ngoma.ui.hour
import ai.tambo.foundation.ngoma.ui.messageAuthorLabel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MessagingBridgeMockTest {
    @Test
    fun sendingReplyUpdatesMessageAndConversationPreview() {
        val messaging = MessagingBridgeMock()
        val parent = messaging.messages(1).value.last()

        messaging.send(1, " Réponse test ", parent.id)

        val reply = messaging.messages(1).value.last()
        assertEquals("Réponse test", reply.text)
        assertEquals(1, reply.authorId)
        assertEquals(parent.id, reply.replyToId)
        assertTrue(reply.time > 0L)
        assertEquals(reply, messaging.lastMessage(1))
        assertEquals(reply, messaging.conversations.value.first { it.id == 1L }.lastMessage)
    }

    @Test
    fun openingConversationClearsUnreadWithoutCountingOwnMessageAsUnread() {
        val messaging = MessagingBridgeMock()
        messaging.send(1, "Message envoyé")
        assertEquals(2, messaging.conversations.value.first { it.id == 1L }.unread)

        messaging.markRead(1)

        assertEquals(0, messaging.conversations.value.first { it.id == 1L }.unread)
    }

    @Test
    fun authorLabelUsesCurrentUserAndKnownNames() {
        val users = listOf(User(id = 2, name = "Awa Traoré"))

        assertEquals("Vous", messageAuthorLabel(1, 1, users))
        assertEquals("Awa Traoré", messageAuthorLabel(2, 1, users))
        assertEquals("Utilisateur", messageAuthorLabel(9, 1, users))
    }

    @Test
    fun blankMessageIsIgnored() {
        val messaging = MessagingBridgeMock()
        val before = messaging.messages(1).value.size

        messaging.send(1, "   \n\t  ")

        assertEquals(before, messaging.messages(1).value.size)
    }

    @Test
    fun editingAndDeletingUpdatesConversationPreview() {
        val messaging = MessagingBridgeMock()
        messaging.send(1, "Premier texte")
        val sent = messaging.messages(1).value.last()

        messaging.edit(sent.id, "Texte modifié")
        assertEquals("Texte modifié", messaging.conversations.value.first { it.id == 1L }.lastMessage?.text)

        messaging.delete(sent.id)
        val previewAfterDelete = messaging.conversations.value.first { it.id == 1L }.lastMessage
        assertTrue(previewAfterDelete == null || previewAfterDelete.id != sent.id)
    }

    @Test
    fun hourFormatsTimestampAsHHmm() {
        val formatted = hour(System.currentTimeMillis())
        assertTrue(Regex("""\d{2}:\d{2}""").matches(formatted))
    }
}
