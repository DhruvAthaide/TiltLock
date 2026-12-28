package com.dhruvathaide.tiltlock.data

import java.io.File
import java.io.IOException

private const val VAULT_DIR: String = "vault"

/** Vault files are always named by UUID.randomUUID(), library files in filesDir are not. */
private val STORAGE_NAME: Regex =
    Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

fun vaultDir(filesDir: File): File = File(filesDir, VAULT_DIR)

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

private fun listChildren(directory: File): List<File> =
    directory.listFiles()?.toList()
        ?: throw IOException("Cannot list directory: ${directory.path}")
