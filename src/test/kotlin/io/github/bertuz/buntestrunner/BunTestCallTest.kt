package io.github.bertuz.buntestrunner

import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.github.bertuz.buntestrunner.psi.BunTestCall
import io.github.bertuz.buntestrunner.psi.isBunTestFile

class BunTestCallTest : BasePlatformTestCase() {
    fun `test builds an exact pattern for a nested test`() {
        assertPatterns(
            """describe("a (b)", () => { it("costs 5$", () => {}); });""",
            """^a \(b\)( |$)""",
            """^a \(b\) costs 5\$$""",
        )
    }

    fun `test replaces the placeholders of parametrized tests`() {
        assertPatterns(
            """test.each([[1, 2]])("adds %i to ${'$'}value.x now", () => {});""",
            "^adds .* to .* now$",
        )
    }

    fun `test keeps placeholders in tests that are not parametrized`() {
        assertPatterns("""test("100%s", () => {});""", "^100%s$")
    }

    fun `test replaces the expressions of template strings`() {
        assertPatterns("test(`has \${count} items`, () => {});", "^has .* items$")
    }

    fun `test accepts modifiers and ignores other calls`() {
        assertPatterns(
            """
            test.only("a", () => {});
            it.skipIf(true)("b", () => {});
            test.todo("c");
            regex.test("d");
            test.each([1]);
            """,
            "^a$", "^b$", "^c$",
        )
    }

    fun `test finds the calls in tsx files`() {
        myFixture.configureByText("a.test.tsx", """import { test } from "bun:test"; test("x", () => { <div/>; });""")
        assertEquals(1, myFixture.findAllGutters().size)
    }

    fun `test shows gutters only for bun tests`() {
        val body = """describe("a", () => { it("b", () => {}); });"""

        myFixture.configureByText("one.test.ts", """import { describe, it } from "bun:test"; $body""")
        assertTrue(myFixture.file.isBunTestFile())
        assertEquals(2, myFixture.findAllGutters().size)

        myFixture.configureByText("two.test.ts", body)
        assertFalse(myFixture.file.isBunTestFile())

        myFixture.addFileToProject("bun.lock", "{}")
        assertTrue(myFixture.file.isBunTestFile())

        myFixture.configureByText("three.test.ts", """import { describe, it } from "vitest"; $body""")
        assertFalse(myFixture.file.isBunTestFile())
    }

    private fun assertPatterns(code: String, vararg expected: String) {
        val file = myFixture.configureByText("sample.test.ts", code)
        val patterns = PsiTreeUtil.collectElements(file) { it.firstChild == null }
            .mapNotNull { BunTestCall.fromCalleeLeaf(it)?.namePattern }

        assertEquals(expected.toList(), patterns)
    }
}
