package com.masroofi.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The app is a read-only tracker: it must be technically unable to move money or send data away. */
class SafetyTest {
    private val main = File("src/main")

    @Test fun manifestDeclaresNoPaymentOrDataPermissions() {
        val m = File(main, "AndroidManifest.xml").readText()
        val granted = Regex("<uses-permission\\s+android:name=\"([^\"]+)\"([^>]*)/>").findAll(m)
            .filter { !it.groupValues[2].contains("tools:node=\"remove\"") }.map { it.groupValues[1] }.toList()
        listOf("SEND_SMS", "RECEIVE_SMS", "CALL_PHONE", "READ_CONTACTS", "NFC", "CAMERA", "ACCESS_FINE_LOCATION", "READ_EXTERNAL_STORAGE", "READ_PHONE_STATE")
            .forEach { p -> assertTrue("must not request $p", granted.none { it.endsWith(".$p") }) }
        // the network exists only for app updates (see UpdatePolicy)
        assertTrue(granted.any { it.endsWith(".INTERNET") })
    }

    @Test fun readingOldMessagesIsOptionalAndConfinedToTheHistoryImporter() {
        // READ_SMS is allowed only for the one-time "import past operations" button: it is asked at the tap, never at start-up,
        // and the inbox is touched by a single class that reads (never writes or sends) messages
        val kt = main.walkTopDown().filter { it.extension == "kt" }.toList()
        val inboxUsers = kt.filter { it.readText().contains("content://sms") }.map { it.name }
        assertEquals(listOf("HistoryImporter.kt"), inboxUsers)
        val asked = kt.filter { it.readText().contains("Manifest.permission.READ_SMS") }.map { it.name }.sorted()
        assertEquals(listOf("Cards.kt"), asked)
        assertTrue(kt.none { it.readText().contains("SmsManager") || it.readText().contains("sendTextMessage") })
    }

    @Test fun networkCodeLivesOnlyInTheUpdatePackage() {
        val netTokens = listOf("java.net.", "okhttp", "HttpURLConnection", "retrofit", "WebView", "URL(", "openConnection")
        val outside = main.walkTopDown().filter { it.extension == "kt" && !it.path.contains("/update/") }.flatMap { f ->
            val t = f.readText(); netTokens.filter { t.contains(it) }.map { "${f.name}: $it" }
        }.toList()
        assertTrue("network code outside update/: $outside", outside.isEmpty())
        // the whole app talks to exactly one host
        val urls = main.walkTopDown().filter { it.extension == "kt" }.flatMap { f -> Regex("https?://[A-Za-z0-9._-]+").findAll(f.readText()).map { it.value } }
            .filter { !it.startsWith("http://schemas.openxmlformats.org") }.toSet()   // XML namespace names in the Excel export, never fetched
        assertTrue("only the update host may appear as a literal URL: $urls", urls.all { it == "https://raw.githubusercontent.com" })
        assertEquals("raw.githubusercontent.com", com.masroofi.app.update.UpdatePolicy.HOST)
        assertTrue(com.masroofi.app.update.UpdatePolicy.FEED_URL.startsWith("https://raw.githubusercontent.com/AliHasan122519/MASROOFI/"))
        assertFalse("feed url carries no query", com.masroofi.app.update.UpdatePolicy.FEED_URL.contains("?"))
        val transport = File(main, "java/com/masroofi/app/update/UpdateTransport.kt").readText()
        assertTrue("redirects off", transport.contains("instanceFollowRedirects = false"))
        assertTrue("every request is checked against the policy", transport.contains("UpdatePolicy.isAllowed(url)"))
        assertFalse("no request bodies / data upload", transport.contains("outputStream") && transport.contains("doOutput"))
    }

    @Test fun noPaymentOrNfcCode() {
        val banned = listOf("android.nfc", "HostApduService", "SmsManager", "PaymentRequest", "GooglePay", "IsReadyToPayRequest", "TelephonyManager")
        val hits = main.walkTopDown().filter { it.extension == "kt" }.flatMap { f -> val t = f.readText(); banned.filter { t.contains(it) }.map { "${f.name}: $it" } }.toList()
        assertTrue("found: $hits", hits.isEmpty())
    }

    @Test fun cardNumberIsNeverPersisted() {
        // the linking screen passes only the last digits to the ledger; the validator keeps nothing
        val cards = File(main, "java/com/masroofi/app/ui/screens/Cards.kt").readText()
        assertFalse(cards.contains("last4 = number"))
        assertTrue(cards.contains("number = \"\"; expiry = \"\""))
        assertTrue(cards.contains("FLAG_SECURE"))
    }
}
