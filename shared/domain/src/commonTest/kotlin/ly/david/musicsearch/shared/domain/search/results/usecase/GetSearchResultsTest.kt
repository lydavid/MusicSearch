package ly.david.musicsearch.shared.domain.search.results.usecase

import androidx.paging.PagingData
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import ly.david.musicsearch.shared.domain.listitem.ListItemModel
import ly.david.musicsearch.shared.domain.network.MusicBrainzEntityType
import ly.david.musicsearch.shared.domain.search.results.SearchResultsRepository
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class GetSearchResultsTest {

    private class FakeSearchResultsRepository : SearchResultsRepository {
        val observedQueries = mutableListOf<String>()

        override fun observeSearchResults(
            entity: MusicBrainzEntityType,
            query: String,
        ): Flow<PagingData<ListItemModel>> = flow {
            observedQueries.add(query)
            emit(PagingData.empty())
            awaitCancellation()
        }
    }

    @Test
    fun `each query is searched once even after the query changes many times`() = runTest {
        val repository = FakeSearchResultsRepository()
        val getSearchResults = GetSearchResults(
            searchResultsRepository = repository,
            coroutineScope = backgroundScope,
        )

        // Like SearchPresenter: get the flow for every new query and only collect the latest one.
        var collectJob: Job? = null
        listOf("u", "un", "und").forEach { query ->
            collectJob?.cancel()
            val searchResults = getSearchResults(
                entity = MusicBrainzEntityType.ARTIST,
                query = query,
            )
            collectJob = backgroundScope.launch { searchResults.collect {} }
            advanceTimeBy(1000)
        }

        assertEquals(
            listOf("u", "un", "und"),
            repository.observedQueries,
        )
    }
}
