package ly.david.musicsearch.ui.common.release

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ly.david.musicsearch.shared.domain.DOT_SEPARATOR
import ly.david.musicsearch.shared.domain.UNKNOWN
import ly.david.musicsearch.shared.domain.common.getDateTimePeriod
import ly.david.musicsearch.shared.domain.common.ifNotNullOrEmpty
import ly.david.musicsearch.shared.domain.common.toFlagEmoji
import ly.david.musicsearch.shared.domain.listitem.ReleaseListItemModel
import ly.david.musicsearch.shared.domain.network.MusicBrainzEntityType
import ly.david.musicsearch.ui.common.getIcon
import ly.david.musicsearch.ui.common.icon.EditCollectionIconButton
import ly.david.musicsearch.ui.common.icons.CustomIcons
import ly.david.musicsearch.ui.common.icons.Headphones
import ly.david.musicsearch.ui.common.icons.StarFilled
import ly.david.musicsearch.ui.common.image.ThumbnailImage
import ly.david.musicsearch.ui.common.listitem.HighlightableText
import ly.david.musicsearch.ui.common.listitem.formatPeriod
import ly.david.musicsearch.ui.common.listitem.listItemColors
import ly.david.musicsearch.ui.common.locale.getAnnotatedName
import ly.david.musicsearch.ui.common.text.TextWithIcon
import ly.david.musicsearch.ui.common.theme.TINY_ICON_SIZE
import ly.david.musicsearch.ui.common.theme.TextStyles
import musicsearch.ui.common.generated.resources.Res
import musicsearch.ui.common.generated.resources.lastListenedXAgo
import musicsearch.ui.common.generated.resources.unknownListens
import musicsearch.ui.common.generated.resources.xCompleteListens
import musicsearch.ui.common.generated.resources.xListens
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

@Composable
fun ReleaseListItem(
    release: ReleaseListItemModel,
    filterText: String,
    now: Instant,
    showLastListenedPeriod: Boolean,
    modifier: Modifier = Modifier,
    boldUnvisited: Boolean = true,
    showMoreInfo: Boolean = true,
    requestForMissingCoverArtUrl: suspend () -> Unit = {},
    onClick: ReleaseListItemModel.() -> Unit = {},
    isSelected: Boolean = false,
    onSelect: (String) -> Unit = {},
    onEditCollectionClick: (String) -> Unit = {},
) {
    val latestRequestForMissingCoverArtUrl by rememberUpdatedState(requestForMissingCoverArtUrl)
    LaunchedEffect(key1 = release.id) {
        if (release.imageMetadata == null) {
            latestRequestForMissingCoverArtUrl()
        }
    }

    ListItem(
        headlineContent = {
            HighlightableText(
                text = release.getAnnotatedName(boldUnvisited = boldUnvisited),
                highlightedText = filterText,
                style = TextStyles.getCardBodyTextStyle(),
            )
        },
        modifier = modifier
            .combinedClickable(
                onClick = {
                    onClick(release)
                },
                onLongClick = {
                    onSelect(release.id)
                },
            ),
        colors = listItemColors(isSelected = isSelected),
        supportingContent = {
            Column {
                if (showMoreInfo) {
                    val countryAndDate = release.countryCode.takeIf { it.isNotEmpty() }?.let { countryCode ->
                        buildString {
                            append("${countryCode.toFlagEmoji()} $countryCode")
                            if (release.releaseCountryCount > 1) append(" + ${release.releaseCountryCount - 1}")
                            if (release.date.isNotEmpty()) append("$DOT_SEPARATOR${release.date}")
                        }
                    } ?: release.date
                    if (countryAndDate.isNotEmpty()) {
                        HighlightableText(
                            text = countryAndDate,
                            highlightedText = filterText,
                            style = TextStyles.getCardBodySubTextStyle(),
                            textAlign = TextAlign.End,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }

                    // TODO: formats/tracks count are not currently shown
                    //  consider showing at least in release group's releases to help disambiguate
                    Row {
                        release.formattedFormats.ifNotNullOrEmpty {
                            Text(
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .weight(1f),
                                text = it,
                                style = TextStyles.getCardBodySubTextStyle(),
                            )
                        }

                        release.formattedTracks.ifNotNullOrEmpty {
                            Text(
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .weight(1f),
                                text = it,
                                style = TextStyles.getCardBodySubTextStyle(),
                                textAlign = TextAlign.End,
                            )
                        }
                    }

                    release.formattedArtistCredits.ifNotNullOrEmpty {
                        HighlightableText(
                            text = it,
                            highlightedText = filterText,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .fillMaxWidth(),
                            style = TextStyles.getCardBodySubTextStyle(),
                        )
                    }

                    release.catalogNumbers.ifNotNullOrEmpty {
                        HighlightableText(
                            text = it,
                            highlightedText = filterText,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .fillMaxWidth(),
                            style = TextStyles.getCardBodySubTextStyle(),
                        )
                    }

                    ReleaseListenInfoRow(
                        release = release,
                        now = now,
                        showLastListenedPeriod = showLastListenedPeriod,
                    )
                }
            }
        },
        leadingContent = {
            ThumbnailImage(
                imageMetadata = release.imageMetadata,
                placeholderIcon = MusicBrainzEntityType.RELEASE.getIcon(),
                modifier = Modifier
                    .clickable {
                        onSelect(release.id)
                    },
                isSelected = isSelected,
            )
        },
        trailingContent = {
            EditCollectionIconButton(
                entityListItemModel = release,
                onClick = onEditCollectionClick,
            )
        },
    )
}

@Composable
private fun ReleaseListenInfoRow(
    release: ReleaseListItemModel,
    now: Instant,
    showLastListenedPeriod: Boolean,
) {
    val formattedLastListenedPeriod = release.lastListenedAtMs?.let {
        formatPeriod(
            Instant.fromEpochMilliseconds(it).getDateTimePeriod(now = now),
        )
    }.takeIf { showLastListenedPeriod }

    when (val state = release.listenState) {
        ReleaseListItemModel.ListenState.Hide -> {
            // Do nothing
        }

        is ReleaseListItemModel.ListenState.Known,
        ReleaseListItemModel.ListenState.Unknown,
        -> {
            // TODO: content description seems to be broken again
            Row(
                modifier = Modifier
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val hasListens = state is ReleaseListItemModel.ListenState.Known

                TextWithIcon(
                    imageVector = CustomIcons.Headphones,
                    iconSize = TINY_ICON_SIZE,
                    text = if (hasListens) state.listenCount.toString() else UNKNOWN,
                    mergedContentDescription = if (hasListens) {
                        val listenCount = state.listenCount
                        pluralStringResource(
                            Res.plurals.xListens,
                            listenCount.toInt(),
                            listenCount,
                        )
                    } else {
                        stringResource(Res.string.unknownListens)
                    },
                    textStyle = TextStyles.getCardBodySubTextStyle(),
                )
                if (hasListens && state.completeListenCount > 0) {
                    val completeListenCount = state.completeListenCount
                    TextWithIcon(
                        modifier = Modifier.padding(start = 4.dp),
                        imageVector = CustomIcons.StarFilled,
                        iconSize = TINY_ICON_SIZE,
                        iconTint = MaterialTheme.colorScheme.primary,
                        text = completeListenCount.toString(),
                        textStyle = TextStyles.getCardBodySubTextStyle(),
                        mergedContentDescription = pluralStringResource(
                            Res.plurals.xCompleteListens,
                            completeListenCount.toInt(),
                            completeListenCount,
                        ),
                    )
                }

                formattedLastListenedPeriod?.let {
                    val description = stringResource(Res.string.lastListenedXAgo, it)
                    Text(
                        text = "${DOT_SEPARATOR}$it",
                        style = TextStyles.getCardBodySubTextStyle(),
                        modifier = Modifier.semantics {
                            contentDescription = description
                        },
                    )
                }
            }
        }
    }
}
