package ly.david.musicsearch.data.database.dao

import androidx.paging.PagingSource
import app.cash.sqldelight.Query
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOne
import app.cash.sqldelight.paging3.QueryPagingSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ly.david.musicsearch.data.database.Database
import ly.david.musicsearch.data.database.mapper.mapToSeriesListItemModel
import ly.david.musicsearch.data.musicbrainz.models.core.SeriesMusicBrainzNetworkModel
import ly.david.musicsearch.shared.domain.BrowseMethod
import ly.david.musicsearch.shared.domain.coroutine.CoroutineDispatchers
import ly.david.musicsearch.shared.domain.details.SeriesDetailsModel
import ly.david.musicsearch.shared.domain.listitem.SeriesListItemModel
import ly.david.musicsearch.shared.domain.series.SeriesType
import ly.david.musicsearch.shared.domain.sort.SeriesSortOption
import lydavidmusicsearchdatadatabase.SeriesQueries
import kotlin.time.Clock
import kotlin.time.Instant

class SeriesDao(
    database: Database,
    private val coroutineDispatchers: CoroutineDispatchers,
) : EntityDao {
    override val transacter: SeriesQueries = database.seriesQueries

    fun upsert(
        oldId: String,
        series: SeriesMusicBrainzNetworkModel,
    ) {
        series.run {
            if (oldId != id) {
                delete(oldId)
            }
            transacter.upsert(
                id = id,
                name = name,
                disambiguation = disambiguation.orEmpty(),
                type = type.orEmpty(),
                type_id = typeId.orEmpty(),
            )
        }
    }

    fun upsertAll(series: List<SeriesMusicBrainzNetworkModel>) {
        transacter.transaction {
            series.forEach { series ->
                upsert(
                    oldId = series.id,
                    series = series,
                )
            }
        }
    }

    fun getSeriesForDetails(seriesId: String): SeriesDetailsModel? {
        return transacter.getSeriesForDetails(
            seriesId = seriesId,
            mapper = ::toDetailsModel,
        ).executeAsOneOrNull()
    }

    private fun toDetailsModel(
        id: String,
        name: String,
        disambiguation: String,
        type: String,
        lastUpdated: Instant?,
    ) = SeriesDetailsModel(
        id = id,
        name = name,
        disambiguation = disambiguation,
        type = SeriesType.fromName(type),
        lastUpdated = lastUpdated ?: Clock.System.now(),
    )

    fun delete(id: String) {
        transacter.delete(id)
    }

    fun getSeries(
        browseMethod: BrowseMethod,
        query: String,
        sortOption: SeriesSortOption,
    ): PagingSource<Int, SeriesListItemModel> = when (browseMethod) {
        is BrowseMethod.All -> {
            getAllSeries(
                query = query,
                sortOption = sortOption,
            )
        }

        is BrowseMethod.ByEntity -> {
            getSeriesByCollection(
                entityId = browseMethod.entityId,
                query = query,
                sortOption = sortOption,
            )
        }
    }

    private fun getSeriesByCollection(
        entityId: String,
        query: String,
        sortOption: SeriesSortOption,
    ): PagingSource<Int, SeriesListItemModel> = QueryPagingSource(
        countQuery = getCountOfSeriesByCollectionQuery(
            collectionId = entityId,
            query = query,
        ),
        transacter = transacter,
        context = coroutineDispatchers.io,
        queryProvider = { limit, offset ->
            transacter.getSeriesByCollection(
                collectionId = entityId,
                query = "%$query%",
                wikipediaQuery = wikipediaMatchQuery(query),
                sortBy = sortOption.order.toLong(),
                limit = limit,
                offset = offset,
                mapper = ::mapToSeriesListItemModel,
            )
        },
    )

    private fun getCountOfSeriesByCollectionQuery(
        collectionId: String,
        query: String,
    ): Query<Long> = transacter.getNumberOfSeriesByCollection(
        collectionId = collectionId,
        query = "%$query%",
        wikipediaQuery = wikipediaMatchQuery(query),
    )

    fun observeCountOfSeries(
        browseMethod: BrowseMethod,
        query: String,
    ): Flow<Int> =
        when (browseMethod) {
            is BrowseMethod.ByEntity -> {
                getCountOfSeriesByCollectionQuery(
                    collectionId = browseMethod.entityId,
                    query = query,
                )
            }

            BrowseMethod.All -> {
                getCountOfAllSeries(query = query)
            }
        }
            .asFlow()
            .mapToOne(coroutineDispatchers.io)
            .map { it.toInt() }

    private fun getCountOfAllSeries(
        query: String,
    ): Query<Long> = transacter.getCountOfAllSeries(
        query = "%$query%",
        wikipediaQuery = wikipediaMatchQuery(query),
    )

    private fun getAllSeries(
        query: String,
        sortOption: SeriesSortOption,
    ): PagingSource<Int, SeriesListItemModel> = QueryPagingSource(
        countQuery = getCountOfAllSeries(
            query = query,
        ),
        transacter = transacter,
        context = coroutineDispatchers.io,
        queryProvider = { limit, offset ->
            transacter.getAllSeries(
                query = "%$query%",
                wikipediaQuery = wikipediaMatchQuery(query),
                sortBy = sortOption.order.toLong(),
                limit = limit,
                offset = offset,
                mapper = ::mapToSeriesListItemModel,
            )
        },
    )
}
