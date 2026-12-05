package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.TimeField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

// Utilisateur de NGoma (module 1 : gestion des utilisateurs)
class UserModel : TModel<UserModel>() {

    var name = TextField().default("")
    var bio = TextField().default("")
    var joinedAt = TimeField()
    var identifier = TextField().unique().notNull()
    var passwordHash = TextField().default("") // jamais le mot de passe en clair : TPassword.hash(...)

    @TMignore var name_ by name
    @TMignore var bio_ by bio
    @TMignore var joinedAt_ by joinedAt
    @TMignore var identifier_ by identifier
    @TMignore var passwordHash_ by passwordHash

    companion object {
        val tms by lazy { Tms(UserModel::class) }
    }
}