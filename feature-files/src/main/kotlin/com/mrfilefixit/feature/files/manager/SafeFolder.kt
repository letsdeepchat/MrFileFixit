package com.mrfilefixit.feature.files.manager

import android.content.Context
import com.mrfilefixit.core.domain.dispatchers.DispatcherProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * The Safe Folder: files moved into the app's private storage (filesDir/safe), where other apps, galleries and file
 * managers cannot see them, behind a PIN (and optionally the fingerprint or face unlock). Each file remembers where it
 * came from, so "Move out" puts it back there (or in Download when that folder is gone). Backup is off for the app,
 * so the files never leave the phone. Uninstalling the app deletes them, which the setup screen says.
 */
@Singleton
class SafeFolder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: ManagerStore,
    private val repository: FileRepository,
    private val dispatchers: DispatcherProvider,
) {
    val dir: File get() = File(context.filesDir, "safe").apply { mkdirs() }
    private val index: File get() = File(context.filesDir, "safe_index.json")

    suspend fun hasPin(): Boolean = store.pinHash() != null

    suspend fun setPin(pin: String) = store.setPinHash(PinHasher.hash(pin))

    suspend fun checkPin(pin: String): Boolean = store.pinHash()?.let { PinHasher.verify(pin, it) } ?: false

    suspend fun list(): List<FileItem> = repository.list(dir.absolutePath, showHidden = true)

    /** Moves [paths] into the Safe Folder. Returns how many moved. */
    suspend fun moveIn(paths: List<String>): OperationResult = withContext(dispatchers.io) {
        val origins = readIndex()
        var done = 0
        var failed = 0
        val changed = mutableListOf<String>()
        paths.forEach { path ->
            val source = File(path)
            val name = FileRules.uniqueName(source.name, source.isDirectory) { File(dir, it).exists() }
            val target = File(dir, name)
            val ok = source.renameTo(target) ||
                (source.copyRecursively(target, overwrite = false) && source.deleteRecursively())
            if (ok) {
                origins.put(name, source.absolutePath)
                changed += source.absolutePath
                done++
            } else {
                target.deleteRecursively()
                failed++
            }
        }
        writeIndex(origins)
        repository.scan(changed)
        OperationResult(done, failed, changed)
    }

    /** Moves files out of the Safe Folder, back to where they came from. */
    suspend fun moveOut(paths: List<String>): OperationResult = withContext(dispatchers.io) {
        val origins = readIndex()
        var done = 0
        var failed = 0
        val changed = mutableListOf<String>()
        paths.forEach { path ->
            val source = File(path)
            val origin = origins.optString(source.name).takeIf { it.isNotEmpty() }?.let(::File)
            val parent = origin?.parentFile?.takeIf { it.isDirectory } ?: File(repository.downloadsDir)
            val name = FileRules.uniqueName(origin?.name ?: source.name, source.isDirectory) {
                File(parent, it).exists()
            }
            val target = File(parent, name)
            val ok = source.copyRecursively(target, overwrite = false) && source.deleteRecursively()
            if (ok) {
                origins.remove(source.name)
                changed += target.absolutePath
                done++
            } else {
                failed++
            }
        }
        writeIndex(origins)
        repository.scan(changed)
        OperationResult(done, failed, changed)
    }

    private fun readIndex(): JSONObject = runCatching { JSONObject(index.readText()) }.getOrDefault(JSONObject())

    private fun writeIndex(json: JSONObject) {
        runCatching { index.writeText(json.toString()) }
    }
}

/** Salted PBKDF2-SHA256 for the Safe Folder PIN: "v1:<salt>:<hash>", both Base64. */
object PinHasher {
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val HASH_PARTS = 3
    private const val MIN_PIN = 4
    private const val MAX_PIN = 8

    fun hash(pin: String, salt: ByteArray = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }): String {
        val encoder = Base64.getEncoder()
        return "v1:${encoder.encodeToString(salt)}:${encoder.encodeToString(derive(pin, salt))}"
    }

    fun verify(pin: String, stored: String): Boolean {
        val parts = stored.split(':')
        if (parts.size != HASH_PARTS || parts[0] != "v1") return false
        val decoder = Base64.getDecoder()
        val salt = runCatching { decoder.decode(parts[1]) }.getOrNull() ?: return false
        val expected = runCatching { decoder.decode(parts[2]) }.getOrNull() ?: return false
        return MessageDigest.isEqual(derive(pin, salt), expected)
    }

    /** 4 to 8 digits. */
    fun isValid(pin: String): Boolean = pin.length in MIN_PIN..MAX_PIN && pin.all(Char::isDigit)

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
