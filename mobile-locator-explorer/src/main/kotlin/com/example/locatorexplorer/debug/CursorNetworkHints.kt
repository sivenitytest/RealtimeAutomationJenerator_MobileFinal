package com.example.locatorexplorer.debug

/** Appended to Cursor SDK / bridge errors for corporate VPN and SSL issues. */
object CursorNetworkHints {

    fun enhance(message: String): String {
        if (message.contains("401 Unauthorized", ignoreCase = true) ||
            message.contains("crsr_", ignoreCase = true) ||
            message.contains("API Keys", ignoreCase = true)
        ) {
            return message
        }
        if (!message.contains("Network request failed", ignoreCase = true) &&
            !message.contains("CERTIFICATE", ignoreCase = true) &&
            !message.contains("could not reach Cursor", ignoreCase = true)
        ) {
            return message
        }
        return buildString {
            append(message.trimEnd())
            append("\n\n")
            append(
                "Tips:\n" +
                    "• Backend → Cursor (not Cursor SDK) uses the same key without the Node bridge.\n" +
                    "• Corporate Mac: python3.10 -m pip install truststore, then restart the app.\n" +
                    "• Set SSL_CERT_FILE or NODE_EXTRA_CA_CERTS to your company CA bundle.\n" +
                    "• Check VPN/firewall allows api.cursor.com / api2.cursor.sh.\n" +
                    "• Key must be crsr_... (dashboard) or grok_... (org worker) — not a Gemini key.",
            )
        }
    }
}