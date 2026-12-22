package ly.david.musicsearch.shared.feature.search

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import ly.david.musicsearch.shared.domain.listitem.AreaListItemModel
import ly.david.musicsearch.shared.domain.listitem.ArtistListItemModel
import ly.david.musicsearch.shared.domain.listitem.EventListItemModel
import ly.david.musicsearch.shared.domain.listitem.Footer
import ly.david.musicsearch.shared.domain.listitem.InstrumentListItemModel
import ly.david.musicsearch.shared.domain.listitem.LabelListItemModel
import ly.david.musicsearch.shared.domain.listitem.ListItemModel
import ly.david.musicsearch.shared.domain.listitem.PlaceListItemModel
import ly.david.musicsearch.shared.domain.listitem.RecordingListItemModel
import ly.david.musicsearch.shared.domain.listitem.ReleaseGroupListItemModel
import ly.david.musicsearch.shared.domain.listitem.ReleaseListItemModel
import ly.david.musicsearch.shared.domain.listitem.SearchHeader
import ly.david.musicsearch.shared.domain.listitem.SeriesListItemModel
import ly.david.musicsearch.shared.domain.listitem.WorkListItemModel
import ly.david.musicsearch.shared.domain.network.MusicBrainzEntityType
import ly.david.musicsearch.shared.domain.network.MusicBrainzItemClickHandler
import ly.david.musicsearch.ui.common.area.AreaListItem
import ly.david.musicsearch.ui.common.artist.ArtistListItem
import ly.david.musicsearch.ui.common.event.EventListItem
import ly.david.musicsearch.ui.common.instrument.InstrumentListItem
import ly.david.musicsearch.ui.common.label.LabelListItem
import ly.david.musicsearch.ui.common.paging.ScreenWithPagingLoadingAndError
import ly.david.musicsearch.ui.common.place.PlaceListItem
import ly.david.musicsearch.ui.common.recording.RecordingListItem
import ly.david.musicsearch.ui.common.release.ReleaseListItem
import ly.david.musicsearch.ui.common.releasegroup.ReleaseGroupListItem
import ly.david.musicsearch.ui.common.series.SeriesListItem
import ly.david.musicsearch.ui.common.work.WorkListItem
import musicsearch.ui.common.generated.resources.Res
import musicsearch.ui.common.generated.resources.endOfSearchResults
import musicsearch.ui.common.generated.resources.foundXResults
import musicsearch.ui.common.generated.resources.noResultsFoundSearch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

@Composable
internal fun SearchResultsUi(
    lazyPagingItems: LazyPagingItems<ListItemModel>,
    boldUnvisited: Boolean,
    isPullToRefreshEnabled: Boolean,
    lazyListState: LazyListState = rememberLazyListState(),
    onEditCollectionClick: (String) -> Unit,
    onItemClick: MusicBrainzItemClickHandler = { _, _ -> },
) {
    ScreenWithPagingLoadingAndError(
        lazyPagingItems = lazyPagingItems,
        lazyListState = lazyListState,
        customNoResultsText = stringResource(Res.string.noResultsFoundSearch),
        isPullToRefreshEnabled = isPullToRefreshEnabled,
        itemContent = { listItemModel: ListItemModel? ->
            ListItemUi(
                listItemModel = listItemModel,
                boldUnvisited = boldUnvisited,
                onEditCollectionClick = onEditCollectionClick,
                onItemClick = onItemClick,
            )
        },
    )
}

@Composable
private fun ListItemUi(
    listItemModel: ListItemModel?,
    boldUnvisited: Boolean,
    filterText: String = "", // not used yet
    onEditCollectionClick: (String) -> Unit,
    onItemClick: MusicBrainzItemClickHandler,
) {
    when (listItemModel) {
        is SearchHeader -> {
            Text(
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxWidth(),
                style = MaterialTheme.typography.bodyMedium,
                text = pluralStringResource(
                    resource = Res.plurals.foundXResults,
                    quantity = listItemModel.remoteCount,
                    listItemModel.remoteCount,
                ),
            )
        }

        is AreaListItemModel -> {
            AreaListItem(
                area = listItemModel,
                filterText = filterText,
                boldUnvisited = boldUnvisited,
                showType = true,
                onEditCollectionClick = onEditCollectionClick,
                onAreaClick = {
                    onItemClick(
                        MusicBrainzEntityType.AREA,
                        id,
                    )
                },
            )
        }

        is ArtistListItemModel -> {
            ArtistListItem(
                artist = listItemModel,
                filterText = filterText,
                now = Clock.System.now(),
                showLastListenedPeriod = false,
                boldUnvisited = boldUnvisited,
                onEditCollectionClick = onEditCollectionClick,
                onClick = {
                    onItemClick(
                        MusicBrainzEntityType.ARTIST,
                        id,
                    )
                },
            )
        }

        is EventListItemModel -> {
            EventListItem(
                event = listItemModel,
                filterText = filterText,
                boldUnvisited = boldUnvisited,
                onEditCollectionClick = onEditCollectionClick,
                onEventClick = {
                    onItemClick(
                        MusicBrainzEntityType.EVENT,
                        id,
                    )
                },
            )
        }

        is InstrumentListItemModel -> {
            InstrumentListItem(
                instrument = listItemModel,
                filterText = filterText,
                boldUnvisited = boldUnvisited,
                onEditCollectionClick = onEditCollectionClick,
                onInstrumentClick = {
                    onItemClick(
                        MusicBrainzEntityType.INSTRUMENT,
                        id,
                    )
                },
            )
        }

        is LabelListItemModel -> {
            LabelListItem(
                label = listItemModel,
                filterText = filterText,
                boldUnvisited = boldUnvisited,
                onEditCollectionClick = onEditCollectionClick,
                onLabelClick = {
                    onItemClick(
                        MusicBrainzEntityType.LABEL,
                        id,
                    )
                },
            )
        }

        is PlaceListItemModel -> {
            PlaceListItem(
                place = listItemModel,
                filterText = filterText,
                boldUnvisited = boldUnvisited,
                onEditCollectionClick = onEditCollectionClick,
                onPlaceClick = {
                    onItemClick(
                        MusicBrainzEntityType.PLACE,
                        id,
                    )
                },
            )
        }

        is RecordingListItemModel -> {
            RecordingListItem(
                recording = listItemModel,
                filterText = filterText,
                now = Clock.System.now(),
                showLastListenedPeriod = false,
                boldUnvisited = boldUnvisited,
                onEditCollectionClick = onEditCollectionClick,
                onRecordingClick = {
                    onItemClick(
                        MusicBrainzEntityType.RECORDING,
                        id,
                    )
                },
            )
        }

        is ReleaseListItemModel -> {
            ReleaseListItem(
                release = listItemModel,
                filterText = filterText,
                now = Clock.System.now(),
                showLastListenedPeriod = false,
                boldUnvisited = boldUnvisited,
                onEditCollectionClick = onEditCollectionClick,
                onClick = {
                    onItemClick(
                        MusicBrainzEntityType.RELEASE,
                        id,
                    )
                },
            )
        }

        is ReleaseGroupListItemModel -> {
            ReleaseGroupListItem(
                releaseGroup = listItemModel,
                filterText = filterText,
                now = Clock.System.now(),
                showLastListenedPeriod = false,
                boldUnvisited = boldUnvisited,
                onEditCollectionClick = onEditCollectionClick,
                showType = true,
                onClick = {
                    onItemClick(
                        MusicBrainzEntityType.RELEASE_GROUP,
                        id,
                    )
                },
            )
        }

        is SeriesListItemModel -> {
            SeriesListItem(
                series = listItemModel,
                filterText = filterText,
                boldUnvisited = boldUnvisited,
                onEditCollectionClick = onEditCollectionClick,
                onSeriesClick = {
                    onItemClick(
                        MusicBrainzEntityType.SERIES,
                        id,
                    )
                },
            )
        }

        is WorkListItemModel -> {
            WorkListItem(
                work = listItemModel,
                filterText = filterText,
                boldUnvisited = boldUnvisited,
                onEditCollectionClick = onEditCollectionClick,
                onWorkClick = {
                    onItemClick(
                        MusicBrainzEntityType.WORK,
                        id,
                    )
                },
            )
        }

        is Footer -> {
            Text(
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxWidth(),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                text = stringResource(Res.string.endOfSearchResults),
            )
        }

        else -> {
            // Null. Do nothing.
        }
    }
}
