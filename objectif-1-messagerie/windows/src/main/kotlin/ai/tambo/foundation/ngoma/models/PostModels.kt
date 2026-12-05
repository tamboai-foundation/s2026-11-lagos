package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.BoolField
import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.advanced.TimeField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

// Publications, commentaires et likes (module 3)
class PostModel : TModel<PostModel>() {

    var author = ModelField(UserModel::class)
    var caption = TextField().default("")
    var mediaPath = TextField().default("") // vide : légende seule
    var time = TimeField()
    var edited = BoolField().default(false)

    @TMignore var author_ by author
    @TMignore var caption_ by caption
    @TMignore var mediaPath_ by mediaPath
    @TMignore var time_ by time
    @TMignore var edited_ by edited

    companion object {
        val tms by lazy { Tms(PostModel::class) }
    }
}

class CommentModel : TModel<CommentModel>() {

    var post = ModelField(PostModel::class)
    var author = ModelField(UserModel::class)
    var parent = ModelField(CommentModel::class).nullable() // commentaire parent : si rempli, c'est une réponse
    var text = TextField().default("")
    var time = TimeField()
    var edited = BoolField().default(false)
    var deleted = BoolField().default(false)

    @TMignore var post_ by post
    @TMignore var author_ by author
    @TMignore var parent_ by parent
    @TMignore var text_ by text
    @TMignore var time_ by time
    @TMignore var edited_ by edited
    @TMignore var deleted_ by deleted

    companion object {
        val tms by lazy { Tms(CommentModel::class) }
    }
}

class PostLikeModel : TModel<PostLikeModel>() {

    var post = ModelField(PostModel::class)
    var user = ModelField(UserModel::class)

    @TMignore var post_ by post
    @TMignore var user_ by user

    companion object {
        val tms by lazy { Tms(PostLikeModel::class) }
    }
}

class CommentLikeModel : TModel<CommentLikeModel>() {

    var comment = ModelField(CommentModel::class)
    var user = ModelField(UserModel::class)

    @TMignore var comment_ by comment
    @TMignore var user_ by user

    companion object {
        val tms by lazy { Tms(CommentLikeModel::class) }
    }
}