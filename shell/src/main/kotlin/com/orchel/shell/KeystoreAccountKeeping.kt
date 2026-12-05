package com.orchel.shell

import android.content.Context
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.orchel.core.account.AccountClient
import com.orchel.core.account.AccountKeeping
import com.orchel.core.account.AccountOrigin
import com.orchel.core.account.AccountSession
import com.orchel.core.account.KeptAccount
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.diagnostics.NoopDiagnostics
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.time.Duration.Companion.milliseconds

/** The accounts of the app at [origin] on this device: its routes, kept by the Android Keystore. */
fun accountSession(context: Context, origin: AccountOrigin, diagnostics: DiagnosticsSink = NoopDiagnostics): AccountSession =
    AccountSession(
        AccountClient(origin, diagnostics),
        KeystoreAccountKeeping(context.applicationContext.noBackupFilesDir, origin),
        // Counts through sleep, as the service's own clock does.
        now = { SystemClock.elapsedRealtime().milliseconds },
    )

/**
 * The device token in one file of [directory] (`noBackupFilesDir`: in no backup or transfer),
 * encrypted with AES-GCM under a key made in and never leaving the Android Keystore, and bound to
 * [origin], so a file of another address opens nothing. A key or a file that is gone, changed or
 * refused reads as nobody signed in; nothing here throws.
 */
class KeystoreAccountKeeping(
    private val directory: File,
    origin: AccountOrigin,
    private val alias: String = ALIAS,
) : AccountKeeping {
    private val bound = "$HEADER ${origin.text}".encodeToByteArray()
    private val file get() = File(directory, FILE)

    @Synchronized
    override fun read(): KeptAccount? = attempt {
        if (!file.exists() || file.length() > MOST_BYTES) return@attempt null
        val bytes = file.readBytes()
        if (bytes.size <= 1 + IV_BYTES || bytes[0] != FORMAT) return@attempt null
        val key = key() ?: return@attempt null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, bytes, 1, IV_BYTES))
        cipher.updateAAD(bound)
        KeptAccount.decode(cipher.doFinal(bytes, 1 + IV_BYTES, bytes.size - 1 - IV_BYTES))
    }

    @Synchronized
    override fun write(account: KeptAccount): Boolean {
        val sealed = attempt { seal(account, key() ?: newKey()) }
            // A key the Keystore will not use any more is replaced; what it sealed is being overwritten.
            ?: attempt { seal(account, newKey()) }
        val written = sealed != null && attempt {
            if (!directory.isDirectory && !directory.mkdirs()) throw IOException("account store unavailable")
            val incoming = File(directory, "$FILE.incoming")
            incoming.writeBytes(sealed)
            incoming.renameTo(file).also { if (!it) incoming.delete() }
        } == true
        // Never an earlier sign-in's token in place of this one's.
        if (!written) clear()
        return written
    }

    @Synchronized
    override fun clear() {
        attempt { file.delete() }
        attempt { File(directory, "$FILE.incoming").delete() }
        // With the key gone, a copy of the file opens nothing either.
        attempt { store().deleteEntry(alias) }
    }

    private fun seal(account: KeptAccount, key: SecretKey): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // The Keystore makes the IV: it refuses one of the caller's.
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == IV_BYTES)
        cipher.updateAAD(bound)
        return byteArrayOf(FORMAT) + cipher.iv + cipher.doFinal(account.encode())
    }

    private fun store(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun key(): SecretKey? = store().getKey(alias, null) as? SecretKey

    private fun newKey(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
        init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        generateKey()
    }

    /** The Keystore's failures are checked and unchecked, and differ by device; none says more than that it did not work. */
    private fun <T> attempt(work: () -> T?): T? = try {
        work()
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IOException) {
        null
    } catch (_: RuntimeException) {
        null
    }

    internal companion object {
        const val FILE = "orchel-account"
        const val ALIAS = "com.orchel.account"
        const val PROVIDER = "AndroidKeyStore"
        private const val HEADER = "orchel-account 1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val FORMAT: Byte = 1
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
        private const val MOST_BYTES = 8_192L
    }
}
