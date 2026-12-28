package com.dhruvathaide.tiltlock.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class VaultStorageTest {

    @get:Rule
    val folder: TemporaryFolder = TemporaryFolder()

    @Test
    fun migrationMovesOnlyVaultFilesAndKeepsTheirContent() {
        val filesDir = folder.root
        val storageName = "0f8fad5b-d9cb-469f-a165-70867728950e"
        File(filesDir, storageName).writeText("ciphertext")
        File(filesDir, "metadata.json").writeText("{}")
        File(filesDir, "profileInstalled").writeText("library file")

        migrateLegacyVault(filesDir)
        migrateLegacyVault(filesDir)

        val stored = listStoredFiles(filesDir)
        assertEquals(listOf(storageName), stored.map { it.name })
        assertEquals("ciphertext", stored.single().readText())
        assertTrue(File(filesDir, "metadata.json").exists())
        assertTrue(File(filesDir, "profileInstalled").exists())
    }

    @Test
    fun clearingRemovesDecryptedCopiesAndNothingElse() {
        val cacheDir = folder.root
        val viewing = File(ensureDirectory(viewerDir(cacheDir)), "view_1.pdf")
        viewing.writeText("plaintext")
        File(cacheDir, "decrypted_2.jpg").writeText("plaintext from 1.0")
        File(cacheDir, "unrelated").writeText("library file")

        clearDecryptedFiles(cacheDir)

        assertEquals(listOf("unrelated"), cacheDir.list()?.toList())
    }
}
