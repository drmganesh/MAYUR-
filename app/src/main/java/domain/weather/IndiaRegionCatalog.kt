package domain.weather

import java.text.Normalizer
import java.util.Locale

/**
 * Complete authoritative catalog of all 28 Indian States and 8 Union Territories (36 regions total)
 * for MAYUR Ambient Weather Mode manual India-wide location selection and geocoding disambiguation.
 */
enum class IndianStateOrUt(
    val id: String,
    val displayName: String,
    val shortCode: String,
    val isUnionTerritory: Boolean,
    val aliases: List<String> = emptyList()
) {
    // --- 28 States (alphabetical) ---
    ANDHRA_PRADESH(
        id = "andhra_pradesh",
        displayName = "Andhra Pradesh",
        shortCode = "AP",
        isUnionTerritory = false
    ),
    ARUNACHAL_PRADESH(
        id = "arunachal_pradesh",
        displayName = "Arunachal Pradesh",
        shortCode = "AR",
        isUnionTerritory = false
    ),
    ASSAM(
        id = "assam",
        displayName = "Assam",
        shortCode = "AS",
        isUnionTerritory = false
    ),
    BIHAR(
        id = "bihar",
        displayName = "Bihar",
        shortCode = "BR",
        isUnionTerritory = false
    ),
    CHHATTISGARH(
        id = "chhattisgarh",
        displayName = "Chhattisgarh",
        shortCode = "CG",
        isUnionTerritory = false,
        aliases = listOf("Chattisgarh")
    ),
    GOA(
        id = "goa",
        displayName = "Goa",
        shortCode = "GA",
        isUnionTerritory = false
    ),
    GUJARAT(
        id = "gujarat",
        displayName = "Gujarat",
        shortCode = "GJ",
        isUnionTerritory = false
    ),
    HARYANA(
        id = "haryana",
        displayName = "Haryana",
        shortCode = "HR",
        isUnionTerritory = false
    ),
    HIMACHAL_PRADESH(
        id = "himachal_pradesh",
        displayName = "Himachal Pradesh",
        shortCode = "HP",
        isUnionTerritory = false
    ),
    JHARKHAND(
        id = "jharkhand",
        displayName = "Jharkhand",
        shortCode = "JH",
        isUnionTerritory = false
    ),
    KARNATAKA(
        id = "karnataka",
        displayName = "Karnataka",
        shortCode = "KA",
        isUnionTerritory = false
    ),
    KERALA(
        id = "kerala",
        displayName = "Kerala",
        shortCode = "KL",
        isUnionTerritory = false
    ),
    MADHYA_PRADESH(
        id = "madhya_pradesh",
        displayName = "Madhya Pradesh",
        shortCode = "MP",
        isUnionTerritory = false
    ),
    MAHARASHTRA(
        id = "maharashtra",
        displayName = "Maharashtra",
        shortCode = "MH",
        isUnionTerritory = false,
        aliases = listOf("Mahārāshtra")
    ),
    MANIPUR(
        id = "manipur",
        displayName = "Manipur",
        shortCode = "MN",
        isUnionTerritory = false
    ),
    MEGHALAYA(
        id = "meghalaya",
        displayName = "Meghalaya",
        shortCode = "ML",
        isUnionTerritory = false
    ),
    MIZORAM(
        id = "mizoram",
        displayName = "Mizoram",
        shortCode = "MZ",
        isUnionTerritory = false
    ),
    NAGALAND(
        id = "nagaland",
        displayName = "Nagaland",
        shortCode = "NL",
        isUnionTerritory = false
    ),
    ODISHA(
        id = "odisha",
        displayName = "Odisha",
        shortCode = "OD",
        isUnionTerritory = false,
        aliases = listOf("Orissa")
    ),
    PUNJAB(
        id = "punjab",
        displayName = "Punjab",
        shortCode = "PB",
        isUnionTerritory = false
    ),
    RAJASTHAN(
        id = "rajasthan",
        displayName = "Rajasthan",
        shortCode = "RJ",
        isUnionTerritory = false
    ),
    SIKKIM(
        id = "sikkim",
        displayName = "Sikkim",
        shortCode = "SK",
        isUnionTerritory = false
    ),
    TAMIL_NADU(
        id = "tamil_nadu",
        displayName = "Tamil Nadu",
        shortCode = "TN",
        isUnionTerritory = false,
        aliases = listOf("Tamilnadu")
    ),
    TELANGANA(
        id = "telangana",
        displayName = "Telangana",
        shortCode = "TS",
        isUnionTerritory = false
    ),
    TRIPURA(
        id = "tripura",
        displayName = "Tripura",
        shortCode = "TR",
        isUnionTerritory = false
    ),
    UTTAR_PRADESH(
        id = "uttar_pradesh",
        displayName = "Uttar Pradesh",
        shortCode = "UP",
        isUnionTerritory = false
    ),
    UTTARAKHAND(
        id = "uttarakhand",
        displayName = "Uttarakhand",
        shortCode = "UK",
        isUnionTerritory = false,
        aliases = listOf("Uttaranchal")
    ),
    WEST_BENGAL(
        id = "west_bengal",
        displayName = "West Bengal",
        shortCode = "WB",
        isUnionTerritory = false,
        aliases = listOf("Bengal")
    ),

    // --- 8 Union Territories (alphabetical) ---
    ANDAMAN_AND_NICOBAR_ISLANDS(
        id = "andaman_and_nicobar_islands",
        displayName = "Andaman and Nicobar Islands",
        shortCode = "AN",
        isUnionTerritory = true,
        aliases = listOf(
            "Andaman and Nicobar",
            "Andaman & Nicobar Islands",
            "Andaman & Nicobar",
            "Andaman Nicobar"
        )
    ),
    CHANDIGARH(
        id = "chandigarh",
        displayName = "Chandigarh",
        shortCode = "CH",
        isUnionTerritory = true
    ),
    DADRA_AND_NAGAR_HAVELI_AND_DAMAN_AND_DIU(
        id = "dadra_and_nagar_haveli_and_daman_and_diu",
        displayName = "Dadra and Nagar Haveli and Daman and Diu",
        shortCode = "DN",
        isUnionTerritory = true,
        aliases = listOf(
            "Dadra & Nagar Haveli and Daman & Diu",
            "Dadra and Nagar Haveli",
            "Daman and Diu",
            "DNHDD"
        )
    ),
    DELHI(
        id = "delhi",
        displayName = "Delhi",
        shortCode = "DL",
        isUnionTerritory = true,
        aliases = listOf(
            "NCT",
            "NCT of Delhi",
            "National Capital Territory of Delhi",
            "New Delhi"
        )
    ),
    JAMMU_AND_KASHMIR(
        id = "jammu_and_kashmir",
        displayName = "Jammu and Kashmir",
        shortCode = "JK",
        isUnionTerritory = true,
        aliases = listOf(
            "Jammu & Kashmir",
            "J&K",
            "Jammu and Kashmīr"
        )
    ),
    LADAKH(
        id = "ladakh",
        displayName = "Ladakh",
        shortCode = "LA",
        isUnionTerritory = true,
        aliases = listOf("Leh Ladakh")
    ),
    LAKSHADWEEP(
        id = "lakshadweep",
        displayName = "Lakshadweep",
        shortCode = "LD",
        isUnionTerritory = true,
        aliases = listOf("Laccadives")
    ),
    PUDUCHERRY(
        id = "puducherry",
        displayName = "Puducherry",
        shortCode = "PY",
        isUnionTerritory = true,
        aliases = listOf("Pondicherry", "Pondichery")
    );

    val categoryLabel: String
        get() = if (isUnionTerritory) "Union Territory" else "State"

    fun matchesAdmin(adminName: String?, fallbackPlaceName: String? = null): Boolean {
        val resolved = fromAdminName(adminName)
        if (resolved == this) return true
        if (!adminName.isNullOrBlank()) {
            val normalizedAdmin = normalizeAdminName(adminName)
            val target = normalizeAdminName(displayName)
            if (normalizedAdmin == target || aliases.any { normalizeAdminName(it) == normalizedAdmin }) {
                return true
            }
        }
        if (isUnionTerritory && !fallbackPlaceName.isNullOrBlank()) {
            val resolvedPlace = fromAdminName(fallbackPlaceName)
            if (resolvedPlace == this) return true
        }
        return false
    }

    companion object {
        val STATES: List<IndianStateOrUt> = entries.filter { !it.isUnionTerritory }
        val UNION_TERRITORIES: List<IndianStateOrUt> = entries.filter { it.isUnionTerritory }

        private val COMBINING_MARKS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
        private val WHITESPACE_REGEX = Regex("\\s+")

        fun normalizeAdminName(raw: String): String {
            val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
            val ascii = COMBINING_MARKS_REGEX.replace(decomposed, "")
            return ascii
                .lowercase(Locale.US)
                .replace("&", " and ")
                .replace(".", " ")
                .replace("-", " ")
                .replace(WHITESPACE_REGEX, " ")
                .trim()
                .removePrefix("union territory of ")
                .removePrefix("national capital territory of ")
                .removePrefix("state of ")
                .removePrefix("nct of ")
                .trim()
        }

        private val lookupByNormalizedName: Map<String, IndianStateOrUt> by lazy {
            buildMap {
                for (region in IndianStateOrUt.entries) {
                    put(normalizeAdminName(region.displayName), region)
                    put(normalizeAdminName(region.id.replace("_", " ")), region)
                    put(region.shortCode.lowercase(Locale.US), region)
                    for (alias in region.aliases) {
                        put(normalizeAdminName(alias), region)
                    }
                }
            }
        }

        fun fromAdminName(raw: String?): IndianStateOrUt? {
            if (raw.isNullOrBlank()) return null
            val normalized = normalizeAdminName(raw)
            if (normalized.isEmpty()) return null
            lookupByNormalizedName[normalized]?.let { return it }
            return entries.firstOrNull { region ->
                val target = normalizeAdminName(region.displayName)
                normalized == target ||
                    region.aliases.any { normalizeAdminName(it) == normalized }
            }
        }

        fun fromId(raw: String?): IndianStateOrUt? {
            if (raw.isNullOrBlank()) return null
            return entries.firstOrNull { it.id.equals(raw.trim(), ignoreCase = true) }
        }
    }
}
