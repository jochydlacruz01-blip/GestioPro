package com.gestiopro.app.data.local

import java.util.Currency
import java.util.Locale

/**
 * Bank-account balances are stored in minor units (cents). Until the ledger
 * supports variable ISO-4217 exponents, only currencies with exactly two
 * fractional digits are offered for bank accounts.
 */
object BankAccountCurrency {
    private val displayLocale = Locale("es", "DO")

    fun normalizeCode(code: String): String = code.trim().uppercase(Locale.ROOT)

    fun isSupported(code: String): Boolean = runCatching {
        val normalized = normalizeCode(code)
        normalized.length == 3 && Currency.getInstance(normalized).defaultFractionDigits == 2
    }.getOrDefault(false)

    fun supportedCurrencies(): List<Currency> =
        Currency.getAvailableCurrencies()
            .filter { it.defaultFractionDigits == 2 }
            .sortedWith(compareBy<Currency>({ it.getDisplayName(displayLocale) }, { it.currencyCode }))

    fun displayName(code: String): String {
        val currency = Currency.getInstance(normalizeCode(code))
        return "${currency.getDisplayName(displayLocale)} · ${currency.currencyCode} (${currency.getSymbol(displayLocale)})"
    }
}
