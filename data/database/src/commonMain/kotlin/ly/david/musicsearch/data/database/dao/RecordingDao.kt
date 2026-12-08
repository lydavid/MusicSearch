package ly.david.musicsearch.data.database.dao

import androidx.paging.PagingSource
import app.cash.sqldelight.Query
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOne
import app.cash.sqldelight.paging3.QueryPagingSource
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ly.david.musicsearch.data.database.Database
import ly.david.musicsearch.data.database.mapper.mapToRecordingListItemModel
import ly.david.musicsearch.data.musicbrainz.models.core.RecordingMusicBrainzNetworkModel
import ly.david.musicsearch.shared.domain.BrowseMethod
import ly.david.musicsearch.shared.domain.coroutine.CoroutineDispatchers
import ly.david.musicsearch.shared.domain.details.RecordingDetailsModel
import ly.david.musicsearch.shared.domain.listitem.RecordingListItemModel
import ly.david.musicsearch.shared.domain.network.MusicBrainzEntityType
import ly.david.musicsearch.shared.domain.sort.RecordingSortOption
import lydavidmusicsearchdatadatabase.Recordings_by_entity
import kotlin.time.Clock
import kotlin.time.Instant

class RecordingDao(
    private val database: Database,
    private val artistCreditDao: ArtistCreditDao,
    private val coroutineDispatchers: CoroutineDispatchers,
) : EntityDao {
    override val transacter = database.recordingQueries

    fun upsert(
        oldId: String,
        recording: RecordingMusicBrainzNetworkModel,
    ) {
        recording.run {
            if (oldId != id) {
                database.trackQueries.updateTracksRecordingId(
                    newId = id,
                    oldId = oldId,
                )
                database.listenQueries.updateListensRecordingId(
                    newId = id,
                    oldId = oldId,
                )
                delete(oldId)
            }
            transacter.upsert(
                id = id,
                name = name,
                disambiguation = disambiguation,
                firstReleaseDate = firstReleaseDate.orEmpty(),
                length = length,
                video = video == true,
            )
            transacter.deleteIsrcs(recordingId = id)
            isrcs?.sorted().orEmpty().forEach { isrc ->
                transacter.insertIsrcs(
                    recordingId = id,
                    isrc = isrc,
                )
            }
            artistCreditDao.insertArtistCredits(
                entityId = recording.id,
                artistCredits = artistCredits,
            )
        }
    }

    // we can do this because lookup, search, and browse all returns the same amount of info that goes into this table
    fun upsertAll(recordings: List<RecordingMusicBrainzNetworkModel>) {
        transacter.transaction {
            recordings.forEach { recording ->
                upsert(oldId = recording.id, recording = recording)
            }
        }
    }

    fun getRecordingForDetails(
        recordingId: String,
        listenBrainzUsername: String,
        numberOfListensToShow: Long,
    ): RecordingDetailsModel? {
        return transacter.transactionWithResult {
            val recording = transacter.getRecordingForDetails(
                recordingId = recordingId,
                username = listenBrainzUsername,
                mapper = ::toDetailsModel,
            ).executeAsOneOrNull()

            recording?.copy(
                latestListensTimestampsMs = transacter.getLatestListensByRecording(
                    recordingId = recordingId,
                    username = listenBrainzUsername,
                    limit = numberOfListensToShow,
                ).executeAsList().mapNotNull { it.listened_at_ms }.toPersistentList(),
            )
        }
    }

    fun getRecordingsByIsrc(
        isrc: String,
    ): List<RecordingListItemModel> {
        return transacter.transactionWithResult {
            transacter.getRecordingsByIsrc(
                isrc = isrc,
                mapper = ::mapToRecordingListItemModel,
            ).executeAsList()
        }
    }

    private fun toDetailsModel(
        id: String,
        name: String,
        disambiguation: String,
        firstReleaseDate: String,
        length: Int?,
        video: Boolean,
        isrcs: String?,
        lastUpdated: Instant?,
        listenCount: Long,
    ) = RecordingDetailsModel(
        id = id,
        name = name,
        firstReleaseDate = firstReleaseDate,
        disambiguation = disambiguation,
        length = length,
        video = video,
        isrcs = isrcs?.split(",").orEmpty().toPersistentList(),
        lastUpdated = lastUpdated ?: Clock.System.now(),
        listenCount = listenCount,
    )

    fun delete(id: String) {
        transacter.deleteRecording(id)
    }

    private fun insertRecordingByEntity(
        entityId: String,
        recordingId: String,
    ) {
        transacter.insertOrIgnoreRecordingByEntity(
            Recordings_by_entity(
                entity_id = entityId,
                recording_id = recordingId,
            ),
        )
    }

    fun insertRecordingsByEntity(
        entityId: String,
        recordingIds: List<String>,
    ) {
        return transacter.transaction {
            recordingIds.forEach { recordingId ->
                insertRecordingByEntity(
                    recordingId = recordingId,
                    entityId = entityId,
                )
            }
        }
    }

    fun deleteRecordingLinksByEntity(entityId: String) {
        transacter.deleteRecordingLinksByEntity(entityId)
    }

    fun getCountOfRecordingsByEntity(entityId: String): Int =
        getCountOfRecordingsByEntityQuery(
            entityId = entityId,
            query = "",
        )
            .executeAsOne()
            .toInt()

    fun getRecordings(
        browseMethod: BrowseMethod,
        query: String,
        username: String,
        sortOption: RecordingSortOption,
    ): PagingSource<Int, RecordingListItemModel> = when (browseMethod) {
        is BrowseMethod.All -> {
            getAllRecordings(
                query = query,
                username = username,
                sortOption = sortOption,
            )
        }

        is BrowseMethod.ByEntity -> {
            if (browseMethod.entityType == MusicBrainzEntityType.COLLECTION) {
                getRecordingsByCollection(
                    collectionId = browseMethod.entityId,
                    query = query,
                    username = username,
                    sortOption = sortOption,
                )
            } else {
                getRecordingsByEntity(
                    entityId = browseMethod.entityId,
                    query = query,
                    username = username,
                    sortOption = sortOption,
                )
            }
        }
    }

    fun observeCountOfRecordings(
        browseMethod: BrowseMethod,
        query: String,
    ): Flow<Int> =
        when (browseMethod) {
            is BrowseMethod.ByEntity -> {
                if (browseMethod.entityType == MusicBrainzEntityType.COLLECTION) {
                    getCountOfRecordingsByCollectionQuery(
                        collectionId = browseMethod.entityId,
                        query = query,
                    )
                } else {
                    getCountOfRecordingsByEntityQuery(
                        entityId = browseMethod.entityId,
                        query = query,
                    )
                }
            }

            BrowseMethod.All -> {
                getCountOfAllRecordings(query = query)
            }
        }
            .asFlow()
            .mapToOne(coroutineDispatchers.io)
            .map { it.toInt() }

    private fun getCountOfAllRecordings(
        query: String,
    ): Query<Long> = transacter.getCountOfAllRecordings(
        query = "%$query%",
        wikipediaQuery = wikipediaMatchQuery(query),
    )

    private fun getAllRecordings(
        query: String,
        username: String,
        sortOption: RecordingSortOption,
    ): PagingSource<Int, RecordingListItemModel> = QueryPagingSource(
        countQuery = getCountOfAllRecordings(
            query = query,
        ),
        transacter = transacter,
        context = coroutineDispatchers.io,
        queryProvider = { limit, offset ->
            transacter.getAllRecordings(
                query = "%$query%",
                wikipediaQuery = wikipediaMatchQuery(query),
                username = username,
                sortBy = sortOption.order.toLong(),
                limit = limit,
                offset = offset,
                mapper = ::mapToRecordingListItemModel,
            )
        },
    )

    private fun getRecordingsByEntity(
        entityId: String,
        query: String,
        username: String,
        sortOption: RecordingSortOption,
    ): PagingSource<Int, RecordingListItemModel> = QueryPagingSource(
        countQuery = getCountOfRecordingsByEntityQuery(entityId, query),
        transacter = transacter,
        context = coroutineDispatchers.io,
        queryProvider = { limit, offset ->
            transacter.getRecordingsByEntity(
                entityId = entityId,
                query = "%$query%",
                wikipediaQuery = wikipediaMatchQuery(query),
                username = username,
                sortBy = sortOption.order.toLong(),
                limit = limit,
                offset = offset,
                mapper = ::mapToRecordingListItemModel,
            )
        },
    )

    private fun getCountOfRecordingsByEntityQuery(
        entityId: String,
        query: String,
    ) = transacter.getNumberOfRecordingsByEntity(
        entityId = entityId,
        query = "%$query%",
        wikipediaQuery = wikipediaMatchQuery(query),
    )

    private fun getRecordingsByCollection(
        collectionId: String,
        query: String,
        username: String,
        sortOption: RecordingSortOption,
    ): PagingSource<Int, RecordingListItemModel> = QueryPagingSource(
        countQuery = getCountOfRecordingsByCollectionQuery(
            collectionId = collectionId,
            query = query,
        ),
        transacter = transacter,
        context = coroutineDispatchers.io,
        queryProvider = { limit, offset ->
            transacter.getRecordingsByCollection(
                collectionId = collectionId,
                query = "%$query%",
                wikipediaQuery = wikipediaMatchQuery(query),
                username = username,
                sortBy = sortOption.order.toLong(),
                limit = limit,
                offset = offset,
                mapper = ::mapToRecordingListItemModel,
            )
        },
    )

    private fun getCountOfRecordingsByCollectionQuery(
        collectionId: String,
        query: String,
    ): Query<Long> = transacter.getNumberOfRecordingsByCollection(
        collectionId = collectionId,
        query = "%$query%",
        wikipediaQuery = wikipediaMatchQuery(query),
    )
}
