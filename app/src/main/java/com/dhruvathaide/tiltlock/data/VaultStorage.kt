package com.dhruvathaide.tiltlock.data

import java.io.File
import java.io.IOException

private const val VAULT_DIR: String = "vault"

/** Must match the cache-path in res/xml/file_paths.xml. */
private const val VIEWER_DIR: String = "viewer"

/** Prefix of the decrypted copies that version 1.0 left in the cacheDir root. */
private const val LEGACY_TEMP_PREFIX: String = "decrypted_"

/** Suffix of an import that has not completed yet. */
private const val PARTIAL_SUFFIX: String = ".part"

/** Vault files are always named by UUID.randomUUID(), library files in filesDir are not. */
private val STORAGE_NAME: Regex =
    Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

fun vaultDir(filesDir: File): File = File(filesDir, VAULT_DIR)

fun viewerDir(cacheDir: File): File = File(cacheDir, VIEWER_DIR)

fun partialFile(filesDir: File, storageName: String): File =
    File(vaultDir(filesDir), storageName + PARTIAL_SUFFIX)

fun ensureDirectory(directory: File): File {
    if (!directory.isDirectory && !directory.mkdirs()) {
        throw IOException("Cannot create directory: ${directory.path}")
    }
    return directory
}

fun listStoredFiles(filesDir: File): List<File> =
    listChildren(ensureDirectory(vaultDir(filesDir))).filter { STORAGE_NAME.matches(it.name) }

/** Moves vault files that version 1.0 kept in the filesDir root. Safe to run repeatedly. */
fun migrateLegacyVault(filesDir: File) {
    val target = ensureDirectory(vaultDir(filesDir))
    listChildren(filesDir)
        .filter { it.isFile && STORAGE_NAME.matches(it.name) }
        .forEach { source ->
            if (!source.renameTo(File(target, source.name))) {
                throw IOException("Cannot move vault file: ${source.path}")
            }
        }
}

/** Removes what is left of imports that were interrupted, for example by the process dying. */
fun clearPartialImports(filesDir: File) {
    listChildren(ensureDirectory(vaultDir(filesDir)))
        .filter { it.name.endsWith(PARTIAL_SUFFIX) }
        .forEach { if (!it.delete()) throw IOException("Cannot delete: ${it.path}") }
}

/** Removes the plaintext copies made for viewing. */
fun clearDecryptedFiles(cacheDir: File) {
    val legacy = listChildren(cacheDir).filter { it.name.startsWith(LEGACY_TEMP_PREFIX) }
    (legacy + viewerDir(cacheDir)).filter { it.exists() }.forEach { entry ->
        if (!entry.deleteRecursively()) throw IOException("Cannot delete: ${entry.path}")
    }
}

private fun listChildren(directory: File): List<File> =
    directory.listFiles()?.toList()
        ?: throw IOException("Cannot list directory: ${directory.path}")
