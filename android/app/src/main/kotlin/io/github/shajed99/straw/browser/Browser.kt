package io.github.shajed99.straw.browser

/** What [io.github.shajed99.straw.bridge.BridgeActivity] needs from the browser window. */
internal interface Browser {
    fun isShowing(): Boolean
    val current: BrowserTab?
    /** The address chosen last, with the request details its page used. */
    val selectedRequest: PlaylistRequest?
    /** The page the user is on, or left last, is private. */
    val inPrivateTab: Boolean
    /** Shows the browser, with [page] in a new tab when given. [result] gets the answer when it is left. */
    fun open(page: String?, result: (Any?) -> Unit)
    fun route(destination: String)
    /** Running downloads, and the one to name on the start page. */
    fun showCount(count: Int, first: Running? = null)
    /** Applies the capture rule again, for a changed setting. */
    fun protect()
    /** Follows a changed theme. */
    fun restyle()
    fun pausePage()
    fun resumePage()
    fun dispose()
}

/** A running download as the start page shows it. [percent] is null while it is unknown. */
internal data class Running(val title: String, val detail: String, val percent: Int?)
