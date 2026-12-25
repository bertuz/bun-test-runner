package io.github.bertuz.buntestrunner.report

/**
 * The URL that connects a test in the results tree to its source.
 *
 * It contains the title, so that the gutter does not show the state of another test after lines move.
 */
data class BunTestLocation(val filePath: String, val line: Int?, val titles: List<String>) {
    fun toUrl() = "$PROTOCOL://$filePath#${line ?: 0}#${titles.joinToString(" > ")}"

    companion object {
        const val PROTOCOL = "bun_test"
        private val urlPath = Regex("""(.*?)#(\d+)#.*""", RegexOption.DOT_MATCHES_ALL)

        fun parsePath(path: String): Pair<String, Int?>? {
            val (filePath, line) = urlPath.matchEntire(path)?.destructured ?: return null
            return filePath to line.toInt().takeIf { it > 0 }
        }
    }
}
