package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.BoolField
import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.advanced.TimeField
import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

// Conversations et messages (module 2)
class ConversationModel : TModel<ConversationModel>() {

    var title = TextField().default("")
    var unread = IntField().default(0)
    var pinned = BoolField().default(false)
    var muted = BoolField().default(false)
    var archived = BoolField().default(false)

    @TMignore var title_ by title
    @TMignore var unread_ by unread
    @TMignore var pinned_ by pinned
    @TMignore var muted_ by muted
    @TMignore var archived_ by archived

    companion object {
        val tms by lazy { Tms(ConversationModel::class) }
    }
}

class MessageModel : TModel<MessageModel>() {

    var conversation = ModelField(ConversationModel::class) // la conversation du message
    var author = ModelField(UserModel::class)               // l'auteur
    var replyTo = ModelField(MessageModel::class).nullable() // message auquel il répond (facultatif)
    var text = TextField().default("")
    var time = TimeField()
    var edited = BoolField().default(false)
    var deleted = BoolField().default(false)

    @TMignore var conversation_ by conversation
    @TMignore var author_ by author
    @TMignore var replyTo_ by replyTo
    @TMignore var text_ by text
    @TMignore var time_ by time
    @TMignore var edited_ by edited
    @TMignore var deleted_ by deleted

    companion object {
        val tms by lazy { Tms(MessageModel::class) }
    }
}

class ReactionModel : TModel<ReactionModel>() {

    var message = ModelField(MessageModel::class)
    var user = ModelField(UserModel::class)
    var emoji = TextField().default("")

    @TMignore var message_ by message
    @TMignore var user_ by user
    @TMignore var emoji_ by emoji

    companion object {
        val tms by lazy { Tms(ReactionModel::class) }
    }
}