package com.callannouncer.call_announcer.bridge

import com.callannouncer.call_announcer.data.AliasEntity
import com.callannouncer.call_announcer.data.AliasRepository
import com.callannouncer.call_announcer.pigeons.AliasHostApi
import com.callannouncer.call_announcer.pigeons.AliasInput
import com.callannouncer.call_announcer.pigeons.AliasLookupResult
import com.callannouncer.call_announcer.pigeons.AliasPage
import com.callannouncer.call_announcer.pigeons.AliasRecord
import com.callannouncer.call_announcer.pigeons.FlutterError
import com.callannouncer.call_announcer.pigeons.PickedContact
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun interface ContactPickerLauncher {
    suspend fun pickContact(): PickedContact?
}

class AliasHostApiImpl(
    private val aliasRepository: AliasRepository,
    private val contactPickerLauncher: ContactPickerLauncher,
) : AliasHostApi {

    override suspend fun listAliases(): List<AliasRecord> = withContext(Dispatchers.IO) {
        aliasRepository.getAll().map { it.toPigeon() }
    }

    override suspend fun listAliasesPage(
        query: String,
        limit: Long,
        offset: Long,
    ): AliasPage = withContext(Dispatchers.IO) {
        val page = aliasRepository.getPage(
            query = query,
            limit = limit.toInt(),
            offset = offset.toInt(),
        )
        AliasPage(
            items = page.items.map { it.toPigeon() },
            totalCount = page.totalCount.toLong(),
            offset = page.offset.toLong(),
            hasMore = page.hasMore,
        )
    }

    override suspend fun upsertAlias(input: AliasInput): AliasRecord = withContext(Dispatchers.IO) {
        try {
            val saved = aliasRepository.upsert(
                id = input.id,
                displayName = input.displayName,
                spokenAlias = input.spokenAlias,
                rawPhoneNumber = input.rawPhoneNumber,
                voipDisplayName = input.voipDisplayName,
                isEnabled = input.isEnabled,
                isVip = input.isVip,
                readMessages = input.readMessages,
            )
            saved.toPigeon()
        } catch (e: IllegalArgumentException) {
            throw FlutterError("INVALID_ALIAS", e.message ?: "Invalid alias input.", null)
        }
    }

    override suspend fun deleteAlias(id: Long) = withContext(Dispatchers.IO) {
        aliasRepository.delete(id)
    }

    override suspend fun setAliasEnabled(id: Long, isEnabled: Boolean) = withContext(Dispatchers.IO) {
        aliasRepository.setEnabled(id, isEnabled)
    }

    override suspend fun testLookup(rawNumber: String): AliasLookupResult = withContext(Dispatchers.IO) {
        val outcome = aliasRepository.lookupByNumber(rawNumber)
        AliasLookupResult(
            rawInput = outcome.normalized.raw,
            normalizedE164 = outcome.normalized.e164,
            lastTenDigits = outcome.normalized.lastTenDigits,
            matchStrategy = outcome.strategy.wireValue,
            matchedAlias = outcome.match?.toPigeon(),
        )
    }

    override suspend fun pickContact(): PickedContact? {
        return contactPickerLauncher.pickContact()
    }

    private fun AliasEntity.toPigeon(): AliasRecord = AliasRecord(
        id = id,
        displayName = displayName,
        spokenAlias = spokenAlias,
        rawPhoneNumber = rawPhoneNumber,
        normalizedE164 = normalizedE164,
        lastTenDigits = lastTenDigits,
        voipDisplayName = voipDisplayName,
        isEnabled = isEnabled,
        isVip = isVip,
        readMessages = readMessages,
        updatedAtMs = updatedAtMs,
    )
}
