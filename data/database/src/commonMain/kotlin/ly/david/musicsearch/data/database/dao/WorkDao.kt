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
import ly.david.musicsearch.data.database.mapper.mapToWorkListItemModel
import ly.david.musicsearch.data.musicbrainz.models.core.WorkMusicBrainzNetworkModel
import ly.david.musicsearch.shared.domain.BrowseMethod
import ly.david.musicsearch.shared.domain.coroutine.CoroutineDispatchers
import ly.david.musicsearch.shared.domain.details.WorkDetailsModel
import ly.david.musicsearch.shared.domain.listitem.WorkListItemModel
import ly.david.musicsearch.shared.domain.network.MusicBrainzEntityType
import ly.david.musicsearch.shared.domain.sort.WorkSortOption
import ly.david.musicsearch.shared.domain.work.WorkType
import lydavidmusicsearchdatadatabase.WorkQueries
import lydavidmusicsearchdatadatabase.Works_by_entity
import kotlin.time.Clock
import kotlin.time.Instant

class WorkDao(
    database: Database,
    private val coroutineDispatchers: CoroutineDispatchers,
) : EntityDao {
    override val transacter: WorkQueries = database.workQueries

    fun upsert(
        oldId: String,
        work: WorkMusicBrainzNetworkModel,
    ) {
        work.run {
            if (oldId != id) {
                delete(oldId)
            }
            transacter.upsert(
                id = id,
                name = name,
                disambiguation = disambiguation.orEmpty(),
                type = type.orEmpty(),
                typeId = typeId.orEmpty(),
                languages = languages.orEmpty(),
                iswcs = iswcs?.sorted().orEmpty(),
            )
        }
    }

    fun upsertAll(works: List<WorkMusicBrainzNetworkModel>) {
        transacter.transaction {
            works.forEach { work ->
                upsert(
                    oldId = work.id,
                    work = work,
                )
            }
        }
    }

    fun getWorkForDetails(
        workId: String,
        listenBrainzUsername: String,
        numberOfListensToShow: Long,
    ): WorkDetailsModel? {
        return transacter.transactionWithResult {
            val work = transacter.getWorkForDetails(
                workId = workId,
                username = listenBrainzUsername,
                mapper = ::toDetailsModel,
            ).executeAsOneOrNull()

            work?.copy(
                latestListensTimestampsMs = transacter.getLatestListensByWork(
                    workId = workId,
                    username = listenBrainzUsername,
                    limit = numberOfListensToShow,
                ).executeAsList().mapNotNull { it.listened_at_ms }.toPersistentList(),
            )
        }
    }

    private fun toDetailsModel(
        id: String,
        name: String,
        disambiguation: String,
        typeId: String,
        languages: List<String>,
        iswcs: List<String>,
        lastUpdated: Instant?,
        listenCount: Long,
    ) = WorkDetailsModel(
        id = id,
        name = name,
        disambiguation = disambiguation,
        type = WorkType.fromId(typeId),
        languages = languages.toPersistentList(),
        iswcs = iswcs.toPersistentList(),
        lastUpdated = lastUpdated ?: Clock.System.now(),
        listenCount = listenCount,
    )

    fun delete(id: String) {
        transacter.deleteWork(id)
        // work attributes are deleted by cascade
    }

    fun insertWorksByEntity(
        entityId: String,
        workIds: List<String>,
    ) {
        transacter.transaction {
            workIds.forEach { workId ->
                transacter.insertOrIgnoreWorkByEntity(
                    Works_by_entity(
                        entity_id = entityId,
                        work_id = workId,
                    ),
                )
            }
        }
    }

    fun deleteWorkLinksByEntity(entityId: String) {
        transacter.deleteWorkLinksByEntity(entityId)
    }

    fun getCountOfWorksByEntity(entityId: String): Int =
        getCountOfWorksByEntityQuery(
            entityId = entityId,
            query = "",
        )
            .executeAsOne()
            .toInt()

    fun getWorks(
        browseMethod: BrowseMethod,
        query: String,
        username: String,
        sortOption: WorkSortOption,
    ): PagingSource<Int, WorkListItemModel> = when (browseMethod) {
        is BrowseMethod.All -> {
            getAllWorks(
                query = query,
                username = username,
                sortOption = sortOption,
            )
        }

        is BrowseMethod.ByEntity -> {
            if (browseMethod.entityType == MusicBrainzEntityType.COLLECTION) {
                getWorksByCollection(
                    collectionId = browseMethod.entityId,
                    query = query,
                    username = username,
                    sortOption = sortOption,
                )
            } else {
                getWorksByEntity(
                    entityId = browseMethod.entityId,
                    query = query,
                    username = username,
                    sortOption = sortOption,
                )
            }
        }
    }

    fun observeCountOfWorks(
        browseMethod: BrowseMethod,
        query: String,
    ): Flow<Int> =
        when (browseMethod) {
            is BrowseMethod.ByEntity -> {
                if (browseMethod.entityType == MusicBrainzEntityType.COLLECTION) {
                    getCountOfWorksByCollectionQuery(
                        collectionId = browseMethod.entityId,
                        query = query,
                    )
                } else {
                    getCountOfWorksByEntityQuery(
                        entityId = browseMethod.entityId,
                        query = query,
                    )
                }
            }

            BrowseMethod.All -> {
                getCountOfAllWorks(query = query)
            }
        }
            .asFlow()
            .mapToOne(coroutineDispatchers.io)
            .map { it.toInt() }

    private fun getCountOfAllWorks(
        query: String,
    ): Query<Long> = transacter.getCountOfAllWorks(
        query = "%$query%",
        wikipediaQuery = wikipediaMatchQuery(query),
    )

    private fun getAllWorks(
        query: String,
        username: String,
        sortOption: WorkSortOption,
    ): PagingSource<Int, WorkListItemModel> = QueryPagingSource(
        countQuery = getCountOfAllWorks(
            query = query,
        ),
        transacter = transacter,
        context = coroutineDispatchers.io,
        queryProvider = { limit, offset ->
            transacter.getAllWorks(
                query = "%$query%",
                wikipediaQuery = wikipediaMatchQuery(query),
                username = username,
                sortBy = sortOption.order.toLong(),
                limit = limit,
                offset = offset,
                mapper = ::mapToWorkListItemModel,
            )
        },
    )

    private fun getWorksByEntity(
        entityId: String,
        query: String,
        username: String,
        sortOption: WorkSortOption,
    ): PagingSource<Int, WorkListItemModel> = QueryPagingSource(
        countQuery = getCountOfWorksByEntityQuery(entityId, query),
        transacter = transacter,
        context = coroutineDispatchers.io,
        queryProvider = { limit, offset ->
            transacter.getWorksByEntity(
                entityId = entityId,
                query = "%$query%",
                wikipediaQuery = wikipediaMatchQuery(query),
                username = username,
                sortBy = sortOption.order.toLong(),
                limit = limit,
                offset = offset,
                mapper = ::mapToWorkListItemModel,
            )
        },
    )

    private fun getCountOfWorksByEntityQuery(
        entityId: String,
        query: String,
    ) = transacter.getNumberOfWorksByEntity(
        entityId = entityId,
        query = "%$query%",
        wikipediaQuery = wikipediaMatchQuery(query),
    )

    private fun getWorksByCollection(
        collectionId: String,
        query: String,
        username: String,
        sortOption: WorkSortOption,
    ): PagingSource<Int, WorkListItemModel> = QueryPagingSource(
        countQuery = getCountOfWorksByCollectionQuery(
            collectionId = collectionId,
            query = query,
        ),
        transacter = transacter,
        context = coroutineDispatchers.io,
        queryProvider = { limit, offset ->
            transacter.getWorksByCollection(
                collectionId = collectionId,
                query = "%$query%",
                wikipediaQuery = wikipediaMatchQuery(query),
                username = username,
                sortBy = sortOption.order.toLong(),
                limit = limit,
                offset = offset,
                mapper = ::mapToWorkListItemModel,
            )
        },
    )

    private fun getCountOfWorksByCollectionQuery(
        collectionId: String,
        query: String,
    ): Query<Long> = transacter.getNumberOfWorksByCollection(
        collectionId = collectionId,
        query = "%$query%",
        wikipediaQuery = wikipediaMatchQuery(query),
    )
}
