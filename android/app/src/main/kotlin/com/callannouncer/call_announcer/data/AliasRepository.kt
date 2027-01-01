package com.callannouncer.call_announcer.data

enum class MatchStrategy(val wireValue: String) {
    EXACT_E164("exact_e164"),
    LAST_TEN_DIGITS("last_ten_digits"),
    VOIP_NAME("voip_name"),
    DISPLAY_NAME("display_name"),
    NONE("none"),
}

data class AliasLookupOutcome(
    val normalized: NormalizedPhone,
    val strategy: MatchStrategy,
    val match: AliasEntity?,
)

data class AliasPageOutcome(
    val items: List<AliasEntity>,
    val totalCount: Int,
    val offset: Int,
    val hasMore: Boolean,
)

class AliasRepository(
    private val aliasDao: AliasDao,
    private val settingsDao: AppSettingsDao,
    private val phoneNormalizer: PhoneNormalizer,
) {
    suspend fun getAll(): List<AliasEntity> = aliasDao.getAll()

    suspend fun getPage(query: String, limit: Int, offset: Int): AliasPageOutcome {
        val safeLimit = limit.coerceIn(1, 100)
        val safeOffset = offset.coerceAtLeast(0)
        val trimmed = query.trim().lowercase()
        val pattern = if (trimmed.isEmpty()) "" else "%$trimmed%"
        val total = aliasDao.countMatching(pattern)
        val items = aliasDao.getPage(pattern, safeLimit, safeOffset)
        return AliasPageOutcome(
            items = items,
            totalCount = total,
            offset = safeOffset,
            hasMore = (safeOffset + items.size) < total,
        )
    }

    suspend fun getDefaultRegion(): String {
        return settingsDao.getSettings()?.defaultRegionCode?.ifBlank { "IN" } ?: "IN"
    }

    suspend fun upsert(
        id: Long?,
        displayName: String,
        spokenAlias: String,
        rawPhoneNumber: String,
        voipDisplayName: String?,
        isEnabled: Boolean,
        isVip: Boolean,
        readMessages: Boolean = false,
    ): AliasEntity {
        val cleanDisplay = displayName.trim()
        require(cleanDisplay.isNotEmpty()) { "Display name cannot be empty." }

        val cleanPhone = rawPhoneNumber.trim()
        require(cleanPhone.isNotEmpty()) { "Phone number cannot be empty." }

        val region = getDefaultRegion()
        val normalized = phoneNormalizer.normalize(cleanPhone, region)
        val cleanSpoken = SpokenTextSanitizer.sanitize(
            spokenAlias.ifBlank { cleanDisplay },
            fallback = cleanDisplay.take(40),
        )
        val normalizedVoip = SpokenTextSanitizer.normalizeVoipName(voipDisplayName)
        val now = System.currentTimeMillis()

        if (id != null && id > 0L) {
            val existing = aliasDao.getById(id)
                ?: throw IllegalArgumentException("Alias with id=$id not found.")
            val updated = existing.copy(
                displayName = cleanDisplay,
                spokenAlias = cleanSpoken,
                rawPhoneNumber = cleanPhone,
                normalizedE164 = normalized.e164,
                lastTenDigits = normalized.lastTenDigits,
                voipDisplayName = normalizedVoip,
                isEnabled = isEnabled,
                isVip = isVip,
                readMessages = readMessages,
                updatedAtMs = now,
            )
            aliasDao.update(updated)
            return updated
        }

        val entity = AliasEntity(
            displayName = cleanDisplay,
            spokenAlias = cleanSpoken,
            rawPhoneNumber = cleanPhone,
            normalizedE164 = normalized.e164,
            lastTenDigits = normalized.lastTenDigits,
            voipDisplayName = normalizedVoip,
            isEnabled = isEnabled,
            isVip = isVip,
            readMessages = readMessages,
            createdAtMs = now,
            updatedAtMs = now,
        )
        val insertedId = aliasDao.insert(entity)
        return entity.copy(id = insertedId)
    }

    suspend fun delete(id: Long) {
        aliasDao.deleteById(id)
    }

    suspend fun setEnabled(id: Long, isEnabled: Boolean) {
        aliasDao.setEnabled(id, isEnabled, System.currentTimeMillis())
    }

    suspend fun lookupByNumber(rawNumber: String): AliasLookupOutcome {
        val region = getDefaultRegion()
        val normalized = phoneNormalizer.normalize(rawNumber, region)

        normalized.e164?.let { e164 ->
            val exact = aliasDao.findByE164(e164)
            if (exact != null) {
                return AliasLookupOutcome(normalized, MatchStrategy.EXACT_E164, exact)
            }
        }

        normalized.lastTenDigits?.let { lastTen ->
            val fallback = aliasDao.findByLastTenDigits(lastTen)
            if (fallback != null) {
                return AliasLookupOutcome(normalized, MatchStrategy.LAST_TEN_DIGITS, fallback)
            }
        }

        return AliasLookupOutcome(normalized, MatchStrategy.NONE, null)
    }

    suspend fun lookupByVoipName(rawTitle: String?): AliasLookupOutcome {
        val emptyNorm = NormalizedPhone(raw = rawTitle.orEmpty(), e164 = null, lastTenDigits = null)
        val normalizedName = SpokenTextSanitizer.normalizeVoipName(rawTitle)
            ?: return AliasLookupOutcome(emptyNorm, MatchStrategy.NONE, null)
        val voipMatch = aliasDao.findByVoipName(normalizedName)
        if (voipMatch != null) {
            return AliasLookupOutcome(emptyNorm, MatchStrategy.VOIP_NAME, voipMatch)
        }
        val displayMatch = aliasDao.findByDisplayNameInsensitive(normalizedName)
        return if (displayMatch != null) {
            AliasLookupOutcome(emptyNorm, MatchStrategy.DISPLAY_NAME, displayMatch)
        } else {
            AliasLookupOutcome(emptyNorm, MatchStrategy.NONE, null)
        }
    }
}
