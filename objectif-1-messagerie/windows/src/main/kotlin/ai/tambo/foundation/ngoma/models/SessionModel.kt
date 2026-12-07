package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

// Session locale : identifiant local de l'utilisateur connecte (0 = personne).
class SessionModel : TModel<SessionModel>() {

    var userId = IntField().default(0)

    @TMignore var userId_ by userId

    companion object {
        val tms by lazy { Tms(SessionModel::class) }
    }
}