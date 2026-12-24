package com.financio.core.backup

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BackupEncryptionTest {
    private val plain = """{"accounts":[{"name":"ING Betaalrekening"}]}"""

    @Test
    fun `round trip returns the original and hides the content`() {
        val encrypted = BackupEncryption.encrypt(plain, "correct horse battery", iterations = 1000)
        assertFalse(encrypted.contains("ING Betaalrekening"))
        assertTrue(BackupEncryption.isEncrypted(encrypted))
        assertEquals(plain, BackupEncryption.decrypt(encrypted, "correct horse battery"))
    }

    @Test
    fun `wrong password and a tampered file are rejected`() {
        val encrypted = BackupEncryption.encrypt(plain, "correct horse battery", iterations = 1000)
        assertThrows(BackupDecryptionException::class.java) { BackupEncryption.decrypt(encrypted, "wrong password!") }
        val marker = "\"data\":\""
        val at = encrypted.indexOf(marker) + marker.length
        val flipped = if (encrypted[at] == 'A') 'B' else 'A'
        val tampered = encrypted.substring(0, at) + flipped + encrypted.substring(at + 1)
        assertTrue(tampered != encrypted)
        assertThrows(BackupDecryptionException::class.java) { BackupEncryption.decrypt(tampered, "correct horse battery") }
    }

    @Test
    fun `two encryptions of the same text differ and short passwords are refused`() {
        assertTrue(BackupEncryption.encrypt(plain, "correct horse battery", iterations = 1000) != BackupEncryption.encrypt(plain, "correct horse battery", iterations = 1000))
        assertThrows(IllegalArgumentException::class.java) { BackupEncryption.encrypt(plain, "kort", iterations = 1000) }
    }

    @Test
    fun `plain backups and other text are not seen as encrypted`() {
        assertFalse(BackupEncryption.isEncrypted(plain))
        assertFalse(BackupEncryption.isEncrypted("Datum;Naam"))
    }

    @Test
    fun `csv text fields that start like a formula get an apostrophe`() {
        assertEquals("'=HYPERLINK(\"x\")", CsvSafety.neutralize("=HYPERLINK(\"x\")"))
        assertEquals("'@SUM(A1)", CsvSafety.neutralize("@SUM(A1)"))
        assertEquals("Albert Heijn", CsvSafety.neutralize("Albert Heijn"))
        assertEquals("", CsvSafety.neutralize(""))
    }
}
