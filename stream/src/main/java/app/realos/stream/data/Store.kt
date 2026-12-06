package app.realos.stream.data

import android.content.Context
import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Files in the app's private storage, which only this app can read:
 *   account.json                  the sign-in
 *   <account hash>/cache/<list>.json the provider's raw lists
 *   <account hash>/profiles.json, prefs.json, state-<profile>.json
 */
object Store {
    val json = Json { ignoreUnknownKeys = true }

    private fun accountFile(ctx: Context) = File(ctx.filesDir, "account.json")

    fun loadAccount(ctx: Context): SavedAccount? = read(accountFile(ctx))

    fun saveAccount(ctx: Context, account: SavedAccount) = write(accountFile(ctx), account)

    fun deleteAccount(ctx: Context) {
        accountFile(ctx).delete()
    }

    fun accountDir(ctx: Context, a: SavedAccount): File {
        val digest = MessageDigest.getInstance("SHA-256").digest("${a.server}|${a.username}".toByteArray())
        return File(ctx.filesDir, digest.take(8).joinToString("") { "%02x".format(it) }).apply { mkdirs() }
    }

    inline fun <reified T> read(file: File): T? =
        runCatching { json.decodeFromString<T>(file.readText()) }.getOrNull()

    inline fun <reified T> write(file: File, value: T) = writeAtomic(file, json.encodeToString(value).toByteArray())

    fun writeAtomic(file: File, data: ByteArray) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeBytes(data)
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
