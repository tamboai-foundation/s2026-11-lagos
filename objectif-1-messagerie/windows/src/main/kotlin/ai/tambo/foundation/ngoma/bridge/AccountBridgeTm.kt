package ai.tambo.foundation.ngoma.bridge

import ai.tambo.foundation.ngoma.models.SessionModel
import ai.tambo.foundation.ngoma.models.UserModel
import ai.tambo.tmodeler.field.operation.*
import ai.tambo.tmodeler.ms.ext.*
import ai.tambo.tmodeler.scheduler.TGate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

// Implementation TModeler de AccountBridge : comptes, session, profil.
class AccountBridgeTm : AccountBridge {

    private val state = MutableStateFlow<User?>(null)
    override val user: StateFlow<User?> = state

    private val all = MutableStateFlow<List<User>>(emptyList())
    override val users: StateFlow<List<User>> = all

    init {
        refreshUsers()
    }

    private fun refreshUsers() {
        TGate.data {
            try {
                all.value = UserModel.tms.all().map { it.toUser() }
            } catch (e: Throwable) {
                e.printStackTrace()
            }
        }
    }

    override suspend fun restoreSession(): User? {
        val result = CompletableDeferred<User?>()
        TGate.data {
            try {
                val saved = SessionModel.tms.all().firstOrNull()
                val id = saved?.userId_ ?: 0L
                var found: User? = null
                if (id != 0L) {
                    found = UserModel.tms.build { filter(it._id eq id) }.firstOrNull()?.toUser()
                }
                result.complete(found)
            } catch (e: Throwable) {
                result.complete(null)
            }
        }
        val restored = result.await()
        state.value = restored
        return restored
    }

    override suspend fun login(identifier: String, password: String): User {
        val clean = identifier.trim()
        val result = CompletableDeferred<User>()
        TGate.data {
            try {
                val found = UserModel.tms.build { filter(it.identifier eq clean) }.firstOrNull()
                if (found == null || !verifyPassword(password, found.passwordHash_)) {
                    result.completeExceptionally(IllegalStateException("Identifiant ou mot de passe incorrect"))
                } else {
                    result.complete(found.toUser())
                }
            } catch (e: Throwable) {
                result.completeExceptionally(e)
            }
        }
        val me = result.await()
        rememberSession(me.id.toLong())
        state.value = me
        refreshUsers()
        return me
    }

    override suspend fun register(name: String, identifier: String, password: String): User {
        val cleanId = identifier.trim()
        val cleanName = name.trim().ifBlank { cleanId }
        require(cleanId.isNotBlank()) { "L'identifiant est obligatoire" }
        require(password.isNotEmpty()) { "Le mot de passe est obligatoire" }
        val hash = hashPassword(password)
        val result = CompletableDeferred<User>()
        TGate.data {
            try {
                val existing = UserModel.tms.build { filter(it.identifier eq cleanId) }
                if (existing.isNotEmpty()) {
                    result.completeExceptionally(IllegalStateException("Cet identifiant est deja utilise"))
                } else {
                    val m = UserModel()
                    m.name_ = cleanName
                    m.bio_ = ""
                    m.joinedAt_ = nowAsLocalDateTime()
                    m.identifier_ = cleanId
                    m.passwordHash_ = hash
                    m.save()
                    val saved = UserModel.tms.build { filter(it.identifier eq cleanId) }.first()
                    result.complete(saved.toUser())
                }
            } catch (e: Throwable) {
                result.completeExceptionally(e)
            }
        }
        val me = result.await()
        rememberSession(me.id.toLong())
        state.value = me
        refreshUsers()
        return me
    }

    override suspend fun logout() {
        rememberSession(0L)
        state.value = null
    }

    override fun updateProfile(name: String, bio: String) {
        val me = state.value ?: return
        val newName = name.trim().ifBlank { me.name }
        val newBio = bio.trim()
        val localId = me.id.toLong()
        TGate.data {
            try {
                val m = UserModel.tms.build { filter(it._id eq localId) }.firstOrNull()
                if (m != null) {
                    m.name_ = newName
                    m.bio_ = newBio
                    m.update()
                }
            } catch (e: Throwable) {
                e.printStackTrace()
            }
        }
        state.value = me.copy(name = newName, bio = newBio)
        all.value = all.value.map { if (it.id == me.id) it.copy(name = newName, bio = newBio) else it }
    }

    override suspend fun deleteAccount() {
        val me = state.value ?: return
        val localId = me.id.toLong()
        val done = CompletableDeferred<Unit>()
        TGate.data {
            try {
                UserModel.tms.build { filter(it._id eq localId) }.firstOrNull()?.delete()
            } catch (e: Throwable) {
                e.printStackTrace()
            } finally {
                done.complete(Unit)
            }
        }
        done.await()
        logout()
        refreshUsers()
    }

    private suspend fun rememberSession(userId: Long) {
        val done = CompletableDeferred<Unit>()
        TGate.data {
            try {
                val s = SessionModel.tms.all().firstOrNull() ?: SessionModel()
                s.userId_ = userId
                s.save()
            } catch (e: Throwable) {
                e.printStackTrace()
            } finally {
                done.complete(Unit)
            }
        }
        done.await()
    }
}

private fun UserModel.toUser(): User =
    User(id = _id_.toInt(), name = name_, bio = bio_, joinedAt = toMillis(joinedAt_))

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

private fun pbkdf2(password: String, salt: ByteArray): ByteArray {
    val spec = PBEKeySpec(password.toCharArray(), salt, 120_000, 256)
    return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
}

private fun hashPassword(password: String): String {
    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
    val enc = Base64.getEncoder()
    return enc.encodeToString(salt) + ":" + enc.encodeToString(pbkdf2(password, salt))
}

private fun verifyPassword(password: String, stored: String): Boolean {
    val parts = stored.split(":")
    if (parts.size != 2) return false
    val dec = Base64.getDecoder()
    val salt = dec.decode(parts[0])
    val expected = dec.decode(parts[1])
    return MessageDigest.isEqual(expected, pbkdf2(password, salt))
}