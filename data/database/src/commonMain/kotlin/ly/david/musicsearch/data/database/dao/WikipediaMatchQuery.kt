package ly.david.musicsearch.data.database.dao

internal const val MIN_WIKIPEDIA_QUERY_LENGTH = 3

internal fun wikipediaMatchQuery(query: String): String? =
    if (query.length < MIN_WIKIPEDIA_QUERY_LENGTH) {
        null
    } else {
        "\"" + query.replace("\"", "\"\"") + "\""
    }
