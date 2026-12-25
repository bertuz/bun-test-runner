package io.github.bertuz.buntestrunner.psi

import com.intellij.lang.javascript.psi.JSCallExpression
import com.intellij.lang.javascript.psi.JSExpression
import com.intellij.lang.javascript.psi.JSLiteralExpression
import com.intellij.lang.javascript.psi.JSReferenceExpression
import com.intellij.lang.javascript.psi.ecma6.JSStringTemplateExpression
import com.intellij.psi.PsiElement
import com.intellij.psi.util.parentsOfType

data class BunTestCall(
    val element: JSCallExpression,
    val isSuite: Boolean,
    val path: List<TestName>,
) {
    val displayPath: List<String>
        get() = path.map { it.display }

    /** Bun matches the pattern against the titles of all the blocks and the test, joined with a space. */
    val namePattern: String
        get() {
            val fullName = path.joinToString(" ") { it.pattern }
            return if (isSuite) "^$fullName( |$)" else "^$fullName$"
        }

    companion object {
        /** Returns the call only for its first leaf, so that each test gets exactly one gutter icon. */
        fun fromCalleeLeaf(leaf: PsiElement): BunTestCall? {
            if (leaf.firstChild != null) return null
            val callee = leaf.parent as? JSReferenceExpression ?: return null
            if (callee.qualifier != null || callee.referenceName !in testFunctions) return null

            return outermostCall(callee)?.let(::from)
        }

        fun enclosing(element: PsiElement): BunTestCall? =
            element.parentsOfType<JSCallExpression>(withSelf = true).firstNotNullOfOrNull(::from)

        private fun from(call: JSCallExpression): BunTestCall? {
            val ownName = TitledCall.from(call) ?: return null
            val suites = call.parentsOfType<JSCallExpression>(withSelf = false)
                .mapNotNull(TitledCall::from)
                .filter { it.isSuite }
                .map { it.name }
                .toList()
                .reversed()

            return BunTestCall(call, ownName.isSuite, suites + ownName.name)
        }

        private fun outermostCall(callee: JSReferenceExpression): JSCallExpression? {
            var current: JSExpression = callee
            while (true) {
                val parent = current.parent
                val isPartOfCallee = when (parent) {
                    is JSReferenceExpression -> parent.qualifier == current
                    is JSCallExpression -> parent.methodExpression == current
                    else -> false
                }
                if (!isPartOfCallee) return current as? JSCallExpression
                current = parent as JSExpression
            }
        }
    }
}

private const val SUITE_FUNCTION = "describe"
private val testFunctions = setOf(SUITE_FUNCTION, "test", "it")
private val plainModifiers = setOf("only", "skip", "todo", "failing", "concurrent", "serial")
private val callableModifiers = setOf("each", "if", "skipIf", "todoIf", "failingIf", "concurrentIf", "serialIf")

private class TitledCall(val isSuite: Boolean, val name: TestName) {
    companion object {
        fun from(call: JSCallExpression): TitledCall? {
            val callee = CalleeChain.from(call.methodExpression) ?: return null
            val arguments = call.argumentList?.arguments ?: return null
            val title = arguments.firstOrNull() ?: return null
            val name = nameOf(title, hasBody = arguments.size > 1) ?: return null

            return TitledCall(
                isSuite = callee.function == SUITE_FUNCTION,
                name = if (callee.isParametrized) name.parametrized() else name,
            )
        }

        private fun nameOf(title: JSExpression, hasBody: Boolean): TestName? {
            if (title is JSStringTemplateExpression) {
                val literalParts = title.stringRangesWithEmpty.map { it.substring(title.text) }
                return TestName.withUnknownParts(title.text.removeSurrounding("`"), literalParts)
            }
            if (title is JSLiteralExpression && title.isStringLiteral) {
                return title.stringValue?.let(TestName::literal)
            }
            return if (hasBody) TestName.unknown(title.text) else null
        }
    }
}

private data class CalleeChain(val function: String, val isParametrized: Boolean) {
    companion object {
        fun from(callee: JSExpression?): CalleeChain? = when (callee) {
            is JSReferenceExpression -> fromReference(callee)
            is JSCallExpression -> fromModifierCall(callee)
            else -> null
        }

        private fun fromReference(reference: JSReferenceExpression): CalleeChain? {
            val name = reference.referenceName ?: return null
            val qualifier = reference.qualifier
            if (qualifier != null) return if (name in plainModifiers) from(qualifier) else null

            return if (name in testFunctions) CalleeChain(name, isParametrized = false) else null
        }

        private fun fromModifierCall(call: JSCallExpression): CalleeChain? {
            val modifier = call.methodExpression as? JSReferenceExpression ?: return null
            if (modifier.referenceName !in callableModifiers) return null
            val chain = from(modifier.qualifier) ?: return null

            return if (modifier.referenceName == "each") chain.copy(isParametrized = true) else chain
        }
    }
}
