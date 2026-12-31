package com.mygenshin.app.data

import androidx.room.withTransaction
import com.mygenshin.core.database.AppPreferencesStore
import com.mygenshin.core.database.MyGenshinDatabase
import com.mygenshin.core.database.dao.AiDao
import com.mygenshin.core.database.dao.BuildPlanDao
import com.mygenshin.core.database.dao.GachaDao
import com.mygenshin.core.database.dao.PinnedGenUiToolDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.model.AppBackupCodec
import com.mygenshin.core.model.AppBackupEnvelope
import com.mygenshin.core.model.AppBackupSummary
import com.mygenshin.core.model.suspendRunCatching
import com.mygenshin.core.model.toBackup
import com.mygenshin.core.model.toDomain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Coordinates portable local data backup and non-destructive merge restore.
 *
 * Strictly excludes all sensitive credentials (Miyoushe Cookies/STokens, AI API keys,
 * and device fingerprints). Every payload passes through [AppBackupCodec]'s size, schema,
 * and zero-credential guards.
 */
class AppBackupManager(
    private val gachaDao: GachaDao,
    private val buildPlanDao: BuildPlanDao,
    private val aiDao: AiDao,
    private val pinnedGenUiToolDao: PinnedGenUiToolDao,
    private val preferencesStore: AppPreferencesStore,
    private val appVersion: String = "1.0.0",
    private val database: MyGenshinDatabase? = null,
) {
    private val restoreMutex = Mutex()

    suspend fun exportBackupJson(): Result<Pair<String, AppBackupSummary>> = withContext(Dispatchers.IO) {
        suspendRunCatching {
            val uids = gachaDao.observeTrackedUids().first()
            val gachaRecords = uids.flatMap { uid ->
                gachaDao.getRecords(uid).map { it.toDomain() }
            }
            val buildPlans = buildPlanDao.observePlans().first().map { it.toDomain() }
            val savedTeams = aiDao.observeSavedTeams().first().map { it.toDomain() }
            val pinnedTools = pinnedGenUiToolDao.observeTools().first().mapNotNull { row ->
                runCatching { row.toDomain().toBackup() }.getOrNull()
            }
            val sessions = aiDao.observeSessions().first().map { it.toDomain() }
            val messages = sessions.flatMap { session ->
                aiDao.getMessages(session.id).map { it.toDomain() }
            }
            val inventory = preferencesStore.materialInventory.first()

            val envelope = AppBackupEnvelope(
                schemaVersion = 1,
                appVersion = appVersion,
                exportedAtMillis = System.currentTimeMillis(),
                gachaRecords = gachaRecords,
                buildPlans = buildPlans,
                savedTeams = savedTeams,
                pinnedGenUiTools = pinnedTools,
                chatSessions = sessions,
                chatMessages = messages,
                materialInventory = inventory,
            )
            val json = AppBackupCodec.encode(envelope)
            val summary = AppBackupCodec.summarize(envelope)
            json to summary
        }
    }

    fun parseBackupJson(rawJson: String): Result<Pair<AppBackupEnvelope, AppBackupSummary>> =
        AppBackupCodec.decode(rawJson).map { envelope ->
            envelope to AppBackupCodec.summarize(envelope)
        }

    suspend fun restoreBackup(envelope: AppBackupEnvelope): Result<AppBackupSummary> = withContext(Dispatchers.IO) {
        restoreMutex.withLock {
            suspendRunCatching {
                val applyRoomChanges: suspend () -> Unit = {
                    if (envelope.gachaRecords.isNotEmpty()) {
                        gachaDao.upsertRecordsAtomically(envelope.gachaRecords.map { it.toEntity() })
                    }

                    envelope.buildPlans.forEach { plan ->
                        val toSave = plan.copy(
                            updatedAtMillis = maxOf(plan.updatedAtMillis, System.currentTimeMillis()),
                        )
                        buildPlanDao.upsertByTarget(toSave.toEntity())
                    }

                    val existingTeams = aiDao.observeSavedTeams().first().map { it.toDomain() }
                    val existingTeamKeys = existingTeams.mapTo(HashSet()) { team ->
                        "${team.title.trim().lowercase()}|${team.members.joinToString(",") { it.name.trim().lowercase() }}"
                    }
                    envelope.savedTeams.forEach { team ->
                        val key = "${team.title.trim().lowercase()}|${team.members.joinToString(",") { it.name.trim().lowercase() }}"
                        if (existingTeamKeys.add(key)) {
                            aiDao.insertSavedTeam(team.copy(id = 0L).toEntity())
                        }
                    }

                    envelope.pinnedGenUiTools.distinctBy { it.id }.forEach { backupTool ->
                        val domain = backupTool.toDomain()
                        if (pinnedGenUiToolDao.getTool(domain.id) == null) {
                            pinnedGenUiToolDao.insertTool(domain.toEntity())
                        }
                    }

                    envelope.chatSessions.forEach { session ->
                        aiDao.upsertSession(session.toEntity())
                    }
                    val validSessionIds = aiDao.observeSessions().first().mapTo(HashSet()) { it.id }
                    envelope.chatMessages.forEach { msg ->
                        if (msg.sessionId in validSessionIds) {
                            aiDao.upsertMessage(msg.toEntity())
                        }
                    }
                }
                if (database != null) {
                    database.withTransaction { applyRoomChanges() }
                } else {
                    applyRoomChanges()
                }

                if (envelope.materialInventory.isNotEmpty()) {
                    preferencesStore.mergeMaterialInventory(envelope.materialInventory)
                }

                AppBackupCodec.summarize(envelope)
            }
        }
    }
}
