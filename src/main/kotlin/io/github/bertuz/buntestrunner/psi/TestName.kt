package io.github.bertuz.buntestrunner.psi

/** A test title as written in the source, where the runtime value of some parts can be unknown. */
data class TestName(val display: String, private val literalParts: List<String>) {
    val pattern: String
        get() = literalParts.joinToString(ANY_TEXT, transform = ::escapeForJavaScriptRegex)

    companion object {
        private const val ANY_TEXT = ".*"
        private val parameterPlaceholder = Regex("""%[a-zA-Z#$%]|\$[\w.#]+""")

        fun literal(text: String) = TestName(text, listOf(text))

        fun withUnknownParts(display: String, literalParts: List<String>) = TestName(display, literalParts)

        fun unknown(display: String) = TestName(display, listOf("", ""))
    }

    /** `test.each` replaces placeholders such as `%i` and `$name` with the values of each case. */
    fun parametrized() = copy(literalParts = literalParts.flatMap { it.split(parameterPlaceholder) })
}

// Regex.escape() emits \Q...\E, which JavaScript does not support.
private fun escapeForJavaScriptRegex(text: String) =
    text.replace(Regex("""[\\^$.*+?()\[\]{}|]""")) { "\\" + it.value }
