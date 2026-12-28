package to.wim.clauder.claudeai

import org.junit.Assert.assertEquals
import org.junit.Test

class ThreadOutputsTest {
    @Test
    fun `outputs give the pull requests, and nothing of the pages and files`() {
        val body = """{"outputs":[
            {"output":{"kind":"frame","ref":"https://claude.ai/artifact/a","title":"Plan"}},
            {"kind":"link","url":"https://example.com/doc"},
            {"kind":"file","ref":"/mnt/project-files/x.md","title":"x.md"},
            {"kind":"link","ref":"https://github.com/wimvdon/clauder/pull/80"}
        ]}"""
        assertEquals(listOf(PrRef("wimvdon", "clauder", 80)), ThreadOutputs.pullRequests(body))
        assertEquals(1, ThreadOutputs.pullRequests("""[{"ref":"https://github.com/a/b/pull/1"}]""").size)
        assertEquals(emptyList<PrRef>(), ThreadOutputs.pullRequests("nope"))
    }
}
