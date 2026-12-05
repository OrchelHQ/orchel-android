package com.orchel.core.install

import com.orchel.core.platform.CoreLock
import com.orchel.core.platform.IOException
import com.orchel.core.platform.PlatformFile
import com.orchel.core.platform.child
import com.orchel.core.platform.deleteFile
import com.orchel.core.platform.fileExists
import com.orchel.core.platform.fillSecureRandom
import com.orchel.core.platform.isDirectoryNow
import com.orchel.core.platform.makeDirectories
import com.orchel.core.platform.readFileLines
import com.orchel.core.platform.renameFileTo
import com.orchel.core.platform.toLowerHex
import com.orchel.core.platform.withLock
import com.orchel.core.platform.writeFileText
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.concurrent.Volatile

/**
 * This install's code for one UTC month (device-counts): 128 bits from a cryptographic random
 * source, as 32 lowercase hex characters. It is derived from nothing on the device, no hardware,
 * advertising or account identifier, and a new month makes a new one, so no install can be followed
 * from one month to the next. Only the transport's check-in body ever holds it; [toString] does not.
 */
class InstallCode internal constructor(internal val hex: String) {
    init {
        require(PATTERN.matches(hex)) { "not an install code" }
    }

    override fun equals(other: Any?): Boolean = other is InstallCode && other.hex == hex
    override fun hashCode(): Int = hex.hashCode()
    override fun toString(): String = "InstallCode"

    companion object {
        internal val PATTERN = Regex("^[0-9a-f]{32}$")

        internal fun random(random: (ByteArray) -> Unit = ::fillSecureRandom): InstallCode {
            val bytes = ByteArray(16).also(random)
            return InstallCode(bytes.toLowerHex())
        }
    }
}

/**
 * What an install keeps: the code of [month], and for each environment the UTC day of its last
 * check-in answered `2xx`. A record of another month is replaced whole, with a new code.
 */
class InstallRecord(val month: YearMonth, val code: InstallCode, val checkedIn: Map<String, LocalDate>) {
    override fun toString(): String = "InstallRecord(month=$month, checkedIn=$checkedIn)"
}

/** Where an install's record lives: app-private storage that no backup carries. */
interface InstallStore {
    /** The stored record, or null when there is none or it cannot be read; an unreadable record is replaced. */
    @Throws(IOException::class)
    fun read(): InstallRecord?

    /** Replaces the stored record in one step: a reader sees the old record or the new one. */
    @Throws(IOException::class)
    fun write(record: InstallRecord)
}

/**
 * The record as one small file in [directory], which on Android is `Context.noBackupFilesDir`: a
 * backup restored to another phone does not carry the code, and clearing the app's data or
 * reinstalling removes it, so that install counts again with a new code.
 */
class FileInstallStore(private val directory: PlatformFile) : InstallStore {
    private val lock = CoreLock()
    private val file get() = directory.child(FILE)

    override fun read(): InstallRecord? = lock.withLock {
        val file = file
        if (!file.fileExists()) return null
        val lines = file.readFileLines()
        if (lines.firstOrNull() != HEADER) return null
        var month: YearMonth? = null
        var code: InstallCode? = null
        val checkedIn = linkedMapOf<String, LocalDate>()
        try {
            for (line in lines.drop(1)) {
                val parts = line.split(' ')
                when (parts.firstOrNull()) {
                    "month" -> month = YearMonth.parse(parts.getOrNull(1) ?: return null)
                    "code" -> code = parts.getOrNull(1)?.takeIf(InstallCode.PATTERN::matches)?.let(::InstallCode) ?: return null
                    "checked-in" -> {
                        if (parts.size != 3) return null
                        checkedIn[parts[1]] = LocalDate.parse(parts[2])
                    }
                    "" -> Unit
                    else -> return null
                }
            }
        } catch (_: IllegalArgumentException) {
            // kotlinx-datetime's parse failures are IllegalArgumentExceptions.
            return null
        }
        return InstallRecord(month ?: return null, code ?: return null, checkedIn)
    }

    override fun write(record: InstallRecord): Unit = lock.withLock {
        if (!directory.isDirectoryNow() && !directory.makeDirectories()) throw IOException("install store unavailable")
        val text = buildString {
            append(HEADER).append('\n')
            append("month ").append(record.month).append('\n')
            append("code ").append(record.code.hex).append('\n')
            for ((environment, day) in record.checkedIn) {
                require(ENVIRONMENT.matches(environment)) { "not an environment" }
                append("checked-in ").append(environment).append(' ').append(day).append('\n')
            }
        }
        val incoming = directory.child("$FILE.incoming")
        incoming.writeFileText(text)
        if (!incoming.renameFileTo(file)) {
            incoming.deleteFile()
            throw IOException("install store unavailable")
        }
    }

    private companion object {
        const val FILE = "orchel-install"
        const val HEADER = "orchel-install 1"
        val ENVIRONMENT = Regex("^[a-z]+$")
    }
}

/**
 * The process's install store. The SDK's Android shell registers `noBackupFilesDir` here when the
 * app process starts, before any session, so a host does nothing for it; on iOS the folder is
 * `OrchelStorage.directory`, under Application Support and excluded from backup. With nothing registered,
 * as in a plain JVM process, no check-in is sent: without a kept code every process would count as
 * a new install.
 */
object InstallStores {
    @Volatile
    private var registered: InstallStore? = null

    /** Keeps this install's record in [directory] from now on. */
    fun register(directory: PlatformFile) {
        registered = FileInstallStore(directory)
    }

    internal fun registered(): InstallStore? = registered
}
