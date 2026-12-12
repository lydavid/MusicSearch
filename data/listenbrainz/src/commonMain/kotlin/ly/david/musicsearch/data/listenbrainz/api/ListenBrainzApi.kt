package ly.david.musicsearch.data.listenbrainz.api

import io.ktor.client.HttpClient
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.call.body
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.AuthProvider
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.appendPathSegments
import io.ktor.http.auth.HttpAuthHeader
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import ly.david.musicsearch.shared.domain.MS_IN_SECOND
import ly.david.musicsearch.shared.domain.app.AppInfo
import ly.david.musicsearch.shared.domain.common.ifNotEmpty
import ly.david.musicsearch.shared.domain.error.ErrorResolution
import ly.david.musicsearch.shared.domain.error.HandledException
import ly.david.musicsearch.shared.domain.listen.ListenBrainzAuthStore
import ly.david.musicsearch.shared.domain.listen.ListenBrainzRepository
import ly.david.musicsearch.shared.domain.listen.ListenSubmission

private const val AUTHORIZATION = "Authorization"

interface ListenBrainzApi {
    suspend fun validateToken(token: String): TokenValidationResponse

    suspend fun getListensByUser(
        username: String,
        minTimestamp: Long? = null,
        maxTimestamp: Long? = null,
        count: Int = DEFAULT_GET_LISTENS_COUNT,
    ): GetListensResponse

    suspend fun submitManualMapping(
        recordingMessyBrainzId: String,
        recordingMusicBrainzId: String,
    )

    suspend fun getManualMapping(
        recordingMessyBrainzId: String,
    ): ManualMappingResponse

    suspend fun getRecordingMetadata(
        recordingMusicBrainzId: String,
    ): RecordingMetadata?

    /**
     * You can only delete your own listens. The authorization header determines the user we delete from.
     */
    suspend fun deleteListen(
        listenedAtMs: Long,
        recordingMessyBrainzId: String,
    )

    suspend fun submitListens(
        listenSubmissions: List<ListenSubmission>,
        appInfo: AppInfo?,
    )

    companion object {
        fun create(
            httpClient: HttpClient,
            authStore: ListenBrainzAuthStore,
            listenBrainzRepository: ListenBrainzRepository,
        ): ListenBrainzApi {
            val extendedClient = httpClient.config {
                defaultRequest {
                    url(listenBrainzRepository.getBaseApiUrl())
                }
                install(Auth) {
                    providers += object : AuthProvider {
                        override val sendWithoutRequest: Boolean = true

                        override suspend fun addRequestHeaders(
                            request: HttpRequestBuilder,
                            authHeader: HttpAuthHeader?,
                        ) {
                            val token = authStore.getUserToken()
                            token.ifNotEmpty {
                                request.headers[AUTHORIZATION] = "Token $token"
                            }
                        }

                        override fun isApplicable(auth: HttpAuthHeader): Boolean = false
                    }
                }
            }
            return ListenBrainzApiImpl(extendedClient)
        }
    }
}

const val DEFAULT_GET_LISTENS_COUNT = 100

/**
 * https://listenbrainz.readthedocs.io/en/latest/users/api/core.html#listenbrainz.webserver.views.api_tools.MAX_ITEMS_PER_GET
 * and
 * https://listenbrainz.readthedocs.io/en/latest/users/api/core.html#listenbrainz.webserver.views.api_tools.MAX_LISTENS_PER_REQUEST
 */
const val MAX_GET_POST_LISTENS_COUNT = 1000

private const val CONTENT_TYPE = "Content-Type"
private const val APPLICATION_JSON = "application/json"

class ListenBrainzApiImpl(
    private val httpClient: HttpClient,
) : ListenBrainzApi {

    override suspend fun validateToken(token: String): TokenValidationResponse {
        return httpClient.get {
            url {
                appendPathSegments("validate-token")
                header(AUTHORIZATION, "Token $token")
            }
        }.body()
    }

    // This will likely timeout if the user has listens spread far apart in time:
    //  https://tickets.metabrainz.org/browse/LB-1584
    override suspend fun getListensByUser(
        username: String,
        minTimestamp: Long?,
        maxTimestamp: Long?,
        count: Int,
    ): GetListensResponse {
        require(!(minTimestamp != null && maxTimestamp != null)) {
            "minTimestamp and maxTimestamp cannot both be set"
        }
        return httpClient.get {
            url {
                appendPathSegments("user/$username/listens")
                // TODO: have a background task to load 1000 at a time if the user wants to load all
                parameter("count", count)
                parameter("min_ts", minTimestamp)
                parameter("max_ts", maxTimestamp)
            }
        }.body()
    }

    @Serializable
    private data class ManualMappingBody(
        @SerialName("recording_msid")
        val recordingMessyBrainzId: String,
        @SerialName("recording_mbid")
        val recordingMusicBrainzId: String,
    )

    override suspend fun submitManualMapping(
        recordingMessyBrainzId: String,
        recordingMusicBrainzId: String,
    ) {
        httpClient.post {
            url {
                appendPathSegments("metadata/submit_manual_mapping/")
                header(CONTENT_TYPE, APPLICATION_JSON)
                setBody(
                    ManualMappingBody(
                        recordingMessyBrainzId = recordingMessyBrainzId,
                        recordingMusicBrainzId = recordingMusicBrainzId,
                    ),
                )
            }
        }
    }

    override suspend fun getManualMapping(recordingMessyBrainzId: String): ManualMappingResponse {
        return httpClient.get {
            url {
                appendPathSegments("metadata/get_manual_mapping/")
                parameter("recording_msid", recordingMessyBrainzId)
            }
        }.body()
    }

    @Suppress("SwallowedException")
    override suspend fun getRecordingMetadata(recordingMusicBrainzId: String): RecordingMetadata? {
        val response = httpClient.get {
            url {
                appendPathSegments("metadata/recording/")
                parameter("recording_mbids", recordingMusicBrainzId)
                parameter("inc", "artist release")
            }
        }
        val recordingMetadata = try {
            response.body<Map<String, RecordingMetadata>>()
        } catch (_: NoTransformationFoundException) {
            throw HandledException(
                userMessage = "ListenBrainz returned an unexpected response.",
                errorResolution = ErrorResolution.Retry,
            )
        }
        return recordingMetadata[recordingMusicBrainzId]
    }

    @Serializable
    private data class DeleteListenBody(
        @SerialName("listened_at")
        val listenedAtS: Long,
        @SerialName("recording_msid")
        val recordingMessyBrainzId: String,
    )

    override suspend fun deleteListen(
        listenedAtMs: Long,
        recordingMessyBrainzId: String,
    ) {
        httpClient.post {
            url {
                appendPathSegments("delete-listen")
                header(CONTENT_TYPE, APPLICATION_JSON)
                setBody(
                    DeleteListenBody(
                        listenedAtS = listenedAtMs / MS_IN_SECOND,
                        recordingMessyBrainzId = recordingMessyBrainzId,
                    ),
                )
            }
        }
    }

    override suspend fun submitListens(
        listenSubmissions: List<ListenSubmission>,
        appInfo: AppInfo?,
    ) {
        httpClient.post {
            url {
                appendPathSegments("submit-listens")
                header(CONTENT_TYPE, APPLICATION_JSON)
                setBody(
                    SubmitListensBody(
                        listenType = "import",
                        listenSubmissions = listenSubmissions.map {
                            it.toListenBrainzListenSubmission(appInfo = appInfo)
                        },
                    ),
                )
            }
        }
    }
}
