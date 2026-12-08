package ly.david.musicsearch.data.database.dao

import androidx.paging.PagingSource
import app.cash.sqldelight.Query
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOne
import app.cash.sqldelight.paging3.QueryPagingSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ly.david.musicsearch.data.database.Database
import ly.david.musicsearch.data.database.mapper.mapToEventListItemModel
import ly.david.musicsearch.data.musicbrainz.models.core.EventMusicBrainzNetworkModel
import ly.david.musicsearch.shared.domain.BrowseMethod
import ly.david.musicsearch.shared.domain.LifeSpanUiModel
import ly.david.musicsearch.shared.domain.coroutine.CoroutineDispatchers
import ly.david.musicsearch.shared.domain.details.EventDetailsModel
import ly.david.musicsearch.shared.domain.event.EventType
import ly.david.musicsearch.shared.domain.listitem.EventListItemModel
import ly.david.musicsearch.shared.domain.network.MusicBrainzEntityType
import ly.david.musicsearch.shared.domain.sort.EventSortOption
import lydavidmusicsearchdatadatabase.Events_by_entity
import kotlin.time.Clock
import kotlin.time.Instant

class EventDao(
    database: Database,
    private val coroutineDispatchers: CoroutineDispatchers,
) : EntityDao {
    override val transacter = database.eventQueries

    fun upsert(
        oldId: String,
        event: EventMusicBrainzNetworkModel,
    ) {
        event.run {
            if (oldId != id) {
                delete(oldId)
            }
            transacter.upsert(
                id = id,
                name = name,
                disambiguation = disambiguation.orEmpty(),
                type = type.orEmpty(),
                type_id = typeId.orEmpty(),
                time = time.orEmpty(),
                cancelled = cancelled == true,
                begin = lifeSpan?.begin.orEmpty(),
                end = lifeSpan?.end.orEmpty(),
                ended = lifeSpan?.ended == true,
            )
        }
    }

    fun upsertAll(events: List<EventMusicBrainzNetworkModel>) {
        transacter.transaction {
            events.forEach { event ->
                upsert(
                    oldId = event.id,
                    event = event,
                )
            }
        }
    }

    fun getEventForDetails(eventId: String): EventDetailsModel? {
        return transacter.getEventForDetails(
            eventId,
            mapper = ::toDetailsModel,
        ).executeAsOneOrNull()
    }

    private fun toDetailsModel(
        id: String,
        name: String,
        disambiguation: String,
        type: String,
        time: String,
        cancelled: Boolean,
        begin: String,
        end: String,
        ended: Boolean,
        lastUpdated: Instant?,
    ) = EventDetailsModel(
        id = id,
        name = name,
        disambiguation = disambiguation,
        type = EventType.fromName(type),
        time = time,
        cancelled = cancelled,
        lifeSpan = LifeSpanUiModel(
            begin = begin,
            end = end,
            ended = ended,
        ),
        lastUpdated = lastUpdated ?: Clock.System.now(),
    )

    fun delete(id: String) {
        transacter.deleteEvent(id)
    }

    fun insertEventsByEntity(
        entityId: String,
        eventIds: List<String>,
    ) {
        transacter.transaction {
            eventIds.forEach { eventId ->
                transacter.insertOrIgnoreEventByEntity(
                    Events_by_entity(
                        entity_id = entityId,
                        event_id = eventId,
                    ),
                )
            }
        }
    }

    fun deleteEventLinksByEntity(entityId: String) {
        transacter.deleteEventLinksByEntity(entityId)
    }

    fun getCountOfEventsByEntity(entityId: String): Int =
        getCountOfEventsByEntityQuery(
            entityId = entityId,
            query = "",
        )
            .executeAsOne()
            .toInt()

    fun getEvents(
        browseMethod: BrowseMethod,
        query: String,
        sortOption: EventSortOption,
    ): PagingSource<Int, EventListItemModel> = when (browseMethod) {
        is BrowseMethod.All -> {
            getAllEvents(
                query = query,
                sortOption = sortOption,
            )
        }

        is BrowseMethod.ByEntity -> {
            if (browseMethod.entityType == MusicBrainzEntityType.COLLECTION) {
                getEventsByCollection(
                    collectionId = browseMethod.entityId,
                    query = query,
                    sortOption = sortOption,
                )
            } else {
                getEventsByEntity(
                    entityId = browseMethod.entityId,
                    query = query,
                    sortOption = sortOption,
                )
            }
        }
    }

    fun observeCountOfEvents(
        browseMethod: BrowseMethod,
        query: String,
    ): Flow<Int> =
        when (browseMethod) {
            is BrowseMethod.ByEntity -> {
                if (browseMethod.entityType == MusicBrainzEntityType.COLLECTION) {
                    getCountOfEventsByCollectionQuery(
                        collectionId = browseMethod.entityId,
                        query = query,
                    )
                } else {
                    getCountOfEventsByEntityQuery(
                        entityId = browseMethod.entityId,
                        query = query,
                    )
                }
            }

            BrowseMethod.All -> {
                getCountOfAllEvents(query = query)
            }
        }
            .asFlow()
            .mapToOne(coroutineDispatchers.io)
            .map { it.toInt() }

    private fun getCountOfAllEvents(
        query: String,
    ): Query<Long> = transacter.getCountOfAllEvents(
        query = "%$query%",
        wikipediaQuery = wikipediaMatchQuery(query),
    )

    private fun getAllEvents(
        query: String,
        sortOption: EventSortOption,
    ): PagingSource<Int, EventListItemModel> = QueryPagingSource(
        countQuery = getCountOfAllEvents(
            query = query,
        ),
        transacter = transacter,
        context = coroutineDispatchers.io,
        queryProvider = { limit, offset ->
            transacter.getAllEvents(
                query = "%$query%",
                wikipediaQuery = wikipediaMatchQuery(query),
                sortBy = sortOption.order.toLong(),
                limit = limit,
                offset = offset,
                mapper = ::mapToEventListItemModel,
            )
        },
    )

    private fun getEventsByEntity(
        entityId: String,
        query: String,
        sortOption: EventSortOption,
    ): PagingSource<Int, EventListItemModel> = QueryPagingSource(
        countQuery = getCountOfEventsByEntityQuery(
            entityId = entityId,
            query = query,
        ),
        transacter = transacter,
        context = coroutineDispatchers.io,
        queryProvider = { limit, offset ->
            transacter.getEventsByEntity(
                entityId = entityId,
                query = "%$query%",
                wikipediaQuery = wikipediaMatchQuery(query),
                sortBy = sortOption.order.toLong(),
                limit = limit,
                offset = offset,
                mapper = ::mapToEventListItemModel,
            )
        },
    )

    private fun getCountOfEventsByEntityQuery(
        entityId: String,
        query: String,
    ) = transacter.getNumberOfEventsByEntity(
        entityId = entityId,
        query = "%$query%",
        wikipediaQuery = wikipediaMatchQuery(query),
    )

    private fun getEventsByCollection(
        collectionId: String,
        query: String,
        sortOption: EventSortOption,
    ): PagingSource<Int, EventListItemModel> = QueryPagingSource(
        countQuery = getCountOfEventsByCollectionQuery(
            collectionId = collectionId,
            query = query,
        ),
        transacter = transacter,
        context = coroutineDispatchers.io,
        queryProvider = { limit, offset ->
            transacter.getEventsByCollection(
                collectionId = collectionId,
                query = "%$query%",
                wikipediaQuery = wikipediaMatchQuery(query),
                sortBy = sortOption.order.toLong(),
                limit = limit,
                offset = offset,
                mapper = ::mapToEventListItemModel,
            )
        },
    )

    private fun getCountOfEventsByCollectionQuery(
        collectionId: String,
        query: String,
    ): Query<Long> = transacter.getNumberOfEventsByCollection(
        collectionId = collectionId,
        query = "%$query%",
        wikipediaQuery = wikipediaMatchQuery(query),
    )
}
