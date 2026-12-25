package io.github.niclar203.kofre.player

/**
 * List shared by the screens inside the app. It goes through memory and not through an Intent because a
 * gallery of thousands of paths does not fit in an Intent.
 */
object Playlist {
    var videos: List<String> = emptyList()
    var photos: List<String> = emptyList()
}
