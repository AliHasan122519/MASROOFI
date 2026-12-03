package com.masroofi.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The app is a read-only tracker: it must be technically unable to move money or send data away. */
class SafetyTest {
    private val main = File("src/main")

    @Test fun manifestDeclaresNoNetworkOrPaymentPermissions() {
        val m = File(main, "AndroidManifest.xml").readText()
        val granted = Regex("<uses-permission\\s+android:name=\"([^\"]+)\"([^>]*)/>").findAll(m)
            .filter { !it.groupValues[2].contains("tools:node=\"remove\"") }.map { it.groupValues[1] }.toList()
        listOf("INTERNET", "SEND_SMS", "RECEIVE_SMS", "READ_SMS", "CALL_PHONE", "READ_CONTACTS", "BIND_NFC_SERVICE", "NFC", "CAMERA", "ACCESS_FINE_LOCATION")
            .forEach { p -> assertTrue("must not request $p", granted.none { it.endsWith(".$p") }) }
        assertTrue("INTERNET is explicitly removed even if a library asks for it", m.contains("android.permission.INTERNET\" tools:node=\"remove\""))
    }

    @Test fun sourceHasNoNetworkOrPaymentCode() {
        val banned = listOf("java.net.", "okhttp", "HttpURLConnection", "retrofit", "WebView", "android.nfc", "HostApduService", "SmsManager", "PaymentRequest", "GooglePay", "IsReadyToPayRequest")
        val hits = main.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            val t = f.readText(); banned.filter { t.contains(it) }.map { "${f.name}: $it" }
        }.toList()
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
