package to.wim.clauder.claudeai

import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.clauder.tasks.OutputLink

class ThreadOutputsTest {
    @Test
    fun `outputs keep openable links and leave pull requests and files out`() {
        val body = """{"outputs":[
            {"output":{"kind":"frame","ref":"https://claude.ai/artifact/a","title":"Plan"}},
            {"kind":"link","url":"https://example.com/doc"},
            {"kind":"link","ref":"https://example.com/doc","title":"Again"},
            {"kind":"file","ref":"/mnt/project-files/x.md","title":"x.md"},
            {"kind":"link","ref":"https://github.com/wimvdon/clauder/pull/80"}
        ]}"""
        assertEquals(
            listOf(OutputLink("https://claude.ai/artifact/a", "Plan"), OutputLink("https://example.com/doc", null)),
            ThreadOutputs.links(body),
        )
        assertEquals(listOf(PrRef("wimvdon", "clauder", 80)), ThreadOutputs.pullRequests(body))
        assertEquals(1, ThreadOutputs.links("""[{"ref":"https://a.example/b"}]""").size)
        assertEquals(emptyList<OutputLink>(), ThreadOutputs.links("nope"))
    }
}
