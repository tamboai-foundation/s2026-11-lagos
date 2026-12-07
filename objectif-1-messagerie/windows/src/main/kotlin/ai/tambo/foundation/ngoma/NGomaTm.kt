package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.models.CommentLikeModel
import ai.tambo.foundation.ngoma.models.CommentModel
import ai.tambo.foundation.ngoma.models.ConversationModel
import ai.tambo.foundation.ngoma.models.MessageModel
import ai.tambo.foundation.ngoma.models.Note
import ai.tambo.foundation.ngoma.models.PostLikeModel
import ai.tambo.foundation.ngoma.models.PostModel
import ai.tambo.foundation.ngoma.models.ReactionModel
import ai.tambo.foundation.ngoma.models.SessionModel
import ai.tambo.foundation.ngoma.models.UserModel
import ai.tambo.tmodeler.db.Tdb
import ai.tambo.tmodeler.extension.synchronization.core.TServerConfigBase
import ai.tambo.tmodeler.modeler.TModeler
import java.io.File

object NGomaTm {
    // Incrementer pour repartir d'une base vide.
    const val DB_VERSION = 3

    fun start() {
        File("./data/").mkdirs()
        TModeler.start().connect(
            Tdb.Builder()
                .type(Tdb.Type.SQLITE)
                .dbDir("./data/")
                .dbName("ngoma-$DB_VERSION")
                .server(TServerConfigBase())
                .accept(Note().clazz().getPackage())
                .start()!!
        )
        Note.tms.commit()
        UserModel.tms.commit()
        SessionModel.tms.commit()
        ConversationModel.tms.commit()
        MessageModel.tms.commit()
        ReactionModel.tms.commit()
        PostModel.tms.commit()
        CommentModel.tms.commit()
        PostLikeModel.tms.commit()
        CommentLikeModel.tms.commit()
    }
}