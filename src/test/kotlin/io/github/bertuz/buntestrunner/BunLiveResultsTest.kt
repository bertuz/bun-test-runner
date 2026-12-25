package io.github.bertuz.buntestrunner

import com.intellij.testFramework.PlatformTestUtil
import io.github.bertuz.buntestrunner.run.BunTestConfiguration

class BunLiveResultsTest : BunRunTestCase() {
    fun `test shows results while the process runs and keeps them when it stops`() {
        val run = start(
            configurationFor(
                """
                import { expect, test } from "bun:test";
                test("quick", () => {});
                test("broken", () => { expect(1).toBe(2); });
                test("endless", () => new Promise(() => {}), 60_000);
                """,
            ),
        )

        PlatformTestUtil.waitWithEventsDispatching("No live results", {
            run.find("endless")?.isInProgress == true && run.find("broken")?.isDefect == true
        }, 20)
        assertTrue(run.find("quick")!!.isPassed)
        assertFalse(run.processHandler.isProcessTerminated)

        run.processHandler.destroyProcess()
        run.waitForEnd()
        assertTrue(run.find("quick")!!.isPassed)
        assertTrue(run.find("endless")!!.wasTerminated())
    }

    fun `test completes the tree when Bun exits before it sends all events`() {
        val root = run(
            configurationFor(
                """
                import { test } from "bun:test";
                for (let index = 0; index < 3000; index++) test("case " + index, () => {});
                """,
            ),
        )

        assertEquals(3000, root.allTests.count { it.isLeaf && it.isPassed })
    }

    fun `test shows failures without a live error`() {
        val root = run(
            configurationFor(
                """
                import { beforeAll, describe, test } from "bun:test";
                test("timeout", () => new Promise(() => {}), 20);
                describe("broken", () => {
                  beforeAll(() => { throw new Error("hook"); });
                  test("not run", () => {});
                });
                """,
            ),
        )

        assertEquals(
            """
            src/live.test.ts
              timeout: failed
              broken
                not run: ignored
                (unnamed): failed
            """.trimIndent(),
            render(root),
        )
        assertEquals("TimeoutError: test timed out", root.allTests.first { it.name == "timeout" }.errorMessage)
    }

    fun `test gives each concurrent test its own error`() {
        val root = run(
            configurationFor(
                """
                import { expect, test } from "bun:test";
                test.concurrent("slow", async () => { await Bun.sleep(40); expect("slow").toBe("x"); });
                test.concurrent("fast", async () => { await Bun.sleep(5); expect("fast").toBe("x"); });
                """,
            ),
        )

        for (name in listOf("slow", "fast")) {
            val message = root.allTests.first { it.name == name }.errorMessage!!
            assertTrue(message, message.contains("Received: \"$name\""))
        }
    }

    fun `test lets a test start another Bun process`() {
        val root = run(
            configurationFor(
                """
                import { expect, test } from "bun:test";
                test("child", () => {
                  expect(Bun.spawnSync([process.execPath, "-e", "0"], { env: process.env }).exitCode).toBe(0);
                });
                """,
            ),
        )

        assertEquals("src/live.test.ts\n  child: passed", render(root))
    }

    private fun configurationFor(code: String): BunTestConfiguration =
        configurationAt(writeTestFile("live.test.ts", code.trimIndent()), "import")
}
