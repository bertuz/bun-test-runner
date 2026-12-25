package io.github.bertuz.buntestrunner

import com.intellij.psi.search.GlobalSearchScope
import io.github.bertuz.buntestrunner.report.BunStackTraceFilter

class BunTestRunTest : BunRunTestCase() {
    fun `test shows the results of a file in the tree`() {
        val root = run(configurationAt("import"))

        assertEquals(
            """
            src/sample.test.ts
              outer
                passes: passed
                fails: failed
                skipped: ignored
                case 1: passed
                case 2: passed
              top level: passed
            """.trimIndent(),
            render(root),
        )
    }

    fun `test hides the tests that the name pattern excludes`() {
        val root = run(configurationAt("\"passes\""))

        assertEquals("src/sample.test.ts\n  outer\n    passes: passed", render(root))
    }

    fun `test runs all the cases of a parametrized test`() {
        val root = run(configurationAt("\"case %i\""))

        assertEquals("src/sample.test.ts\n  outer\n    case 1: passed\n    case 2: passed", render(root))
    }

    fun `test navigates from a result to the source`() {
        val failed = run(configurationAt("import")).allTests.first { it.name == "fails" }

        val location = failed.getLocation(project, GlobalSearchScope.allScope(project))
        assertEquals(sampleTests.indexOf("test(\"fails\""), location!!.psiElement.textOffset)
        assertTrue(failed.errorMessage.orEmpty(), failed.errorMessage!!.contains("Expected: 2"))

        val frame = failed.stacktrace!!.lines().first { it.trim().startsWith("at ") }
        assertNotNull(frame, BunStackTraceFilter(project, projectDirectory).applyFilter(frame, frame.length))
    }

    fun `test shows the results of parallel runs`() {
        val configuration = configurationAt("import")
        writeTestFile("second.test.ts", sampleTests)
        configuration.options.testPath = projectDirectory.resolve("src").toString()
        configuration.options.bunArguments = "--parallel=2"

        val root = run(configuration)
        assertEquals(2, root.children.size)
        assertEquals(12, root.allTests.count { it.isLeaf })
    }

    fun `test hides the address of the inspector`() {
        val run = start(configurationAt("import"))
        run.waitForEnd()

        // The first line is the command, which contains the address as a parameter.
        val bunOutput = run.output.substringAfter("\n")
        assertFalse(bunOutput, bunOutput.contains("ws://"))
        assertFalse(bunOutput, bunOutput.contains("Bun Inspector"))
        assertTrue(bunOutput, bunOutput.contains("top level"))
    }

    private fun configurationAt(text: String) = configurationAt(writeTestFile("sample.test.ts", sampleTests), text)

    private companion object {
        val sampleTests = """
            import { describe, expect, test } from "bun:test";

            describe("outer", () => {
              test("passes", () => { process.stdout.write("no line break"); });
              test("fails", () => { expect(1).toBe(2); });
              test.skip("skipped", () => {});
              test.each([[1], [2]])("case %i", () => {});
            });

            test("top level", () => {});
        """.trimIndent()
    }
}
