package com.ipopulse.app.data

data class Registrar(
    val key: String,
    val name: String,
    val urls: List<String>,
    val aliases: List<String>,
)

/** Official allotment-status pages of IPO registrars (and the exchanges as fallback). */
object Registrars {
    const val BSE_URL = "https://www.bseindia.com/investors/appli_check.aspx"
    const val NSE_URL = "https://www.nseindia.com/invest/check-trades-bids-verify-ipo-bids"

    val all = listOf(
        Registrar(
            "kfin", "KFin Technologies",
            listOf("https://ipostatus.kfintech.com/", "https://kosmic.kfintech.com/ipostatus/"),
            listOf("kfin", "karvy"),
        ),
        Registrar(
            "mufg", "MUFG Intime (Link Intime)",
            listOf("https://in.mpms.mufg.com/Initial_Offer/public-issues.html"),
            listOf("mufg", "link intime", "linkintime", "intime"),
        ),
        Registrar(
            "bigshare", "Bigshare Services",
            listOf("https://ipo.bigshareonline.com/IPO_Status.html"),
            listOf("bigshare"),
        ),
        Registrar(
            "cameo", "Cameo Corporate Services",
            listOf("https://ipostatus.cameoindia.com/"),
            listOf("cameo"),
        ),
        Registrar(
            "skyline", "Skyline Financial Services",
            listOf("https://www.skylinerta.com/ipo.php"),
            listOf("skyline"),
        ),
        Registrar(
            "maashitla", "Maashitla Securities",
            listOf("https://maashitla.com/allotment-status/public-issues"),
            listOf("maashitla"),
        ),
        Registrar(
            "purva", "Purva Sharegistry",
            listOf("https://www.purvashare.com/investor-service/ipo-query"),
            listOf("purva"),
        ),
        // Smaller registrars: their portals change often, so the exchange page is used.
        Registrar("integrated", "Integrated Registry", listOf(BSE_URL), listOf("integrated registry")),
        Registrar("mas", "MAS Services", listOf(BSE_URL), listOf("mas services")),
        Registrar("mudra", "Mudra RTA", listOf(BSE_URL), listOf("mudra")),
    )

    val exchanges = listOf(
        "BSE (all IPOs)" to BSE_URL,
        "NSE (all IPOs)" to NSE_URL,
    )

    fun match(text: String?): Registrar? {
        if (text.isNullOrBlank()) return null
        val l = text.lowercase()
        return all.firstOrNull { r -> r.aliases.any { l.contains(it) } }
    }
}
