package app.unbuilt.ai

import app.unbuilt.data.settings.AnalysisDepth
import app.unbuilt.data.settings.ClaudeModel
import com.anthropic.core.jsonMapper
import com.anthropic.models.beta.AnthropicBeta
import com.fasterxml.jackson.databind.JsonNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClaudeRequestTest {
    private fun body(req: Claude.Request, withEffort: Boolean = true): JsonNode {
        val params = Claude.build(req, withEffort)
        val mapper = jsonMapper()
        return mapper.readTree(mapper.writeValueAsString(params._body()))
    }

    private val req = Claude.Request(
        model = ClaudeModel.OPUS, depth = AnalysisDepth.DETAILED,
        system = Prompts.ANALYZE_SYSTEM, userText = Prompts.analyzeUser(1200, 900, "film camera", null),
        imageJpeg = byteArrayOf(1, 2, 3),
    )

    @Test fun `analysis request uses adaptive thinking, effort, structured output and fallbacks`() {
        val b = body(req)
        assertEquals(ClaudeModel.OPUS.id, b["model"].asText())
        assertEquals("adaptive", b["thinking"]["type"].asText())
        assertEquals("high", b["output_config"]["effort"].asText())
        assertEquals("json_schema", b["output_config"]["format"]["type"].asText())
        val schema = b["output_config"]["format"]["schema"]
        assertEquals("object", schema["type"].asText())
        assertTrue(schema["properties"].has("parts"))
        assertEquals("default", b["fallbacks"].asText())
        assertTrue(b["max_tokens"].asLong() >= 16_000)
    }

    @Test fun `system prompt is cached and the image comes before the text`() {
        val b = body(req)
        assertEquals("ephemeral", b["system"][0]["cache_control"]["type"].asText())
        val content = b["messages"][0]["content"]
        assertEquals("image", content[0]["type"].asText())
        assertEquals("image/jpeg", content[0]["source"]["media_type"].asText())
        assertEquals("AQID", content[0]["source"]["data"].asText())
        assertEquals("text", content[1]["type"].asText())
        assertTrue(content[1]["text"].asText().contains("1200 × 900"))
    }

    @Test fun `server-side fallback beta is requested`() {
        val betas = Claude.build(req).betas().orElse(emptyList())
        assertTrue(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01 in betas)
    }

    @Test fun `depth maps to effort and can be dropped for a retry`() {
        assertEquals("max", body(req.copy(depth = AnalysisDepth.EXHAUSTIVE))["output_config"]["effort"].asText())
        assertEquals("medium", body(req.copy(depth = AnalysisDepth.QUICK))["output_config"]["effort"].asText())
        assertFalse(body(req, withEffort = false)["output_config"].has("effort"))
    }

    @Test fun `no budget tokens or forced tool choice are sent`() {
        val b = body(req)
        assertFalse(b["thinking"].has("budget_tokens"))
        assertFalse(b.has("tool_choice"))
        assertFalse(b.has("temperature"))
    }

    @Test fun `remix request carries no image`() {
        val b = body(Claude.Request(ClaudeModel.SONNET, AnalysisDepth.QUICK, Prompts.REMIX_SYSTEM, "Theme: x"))
        assertEquals(ClaudeModel.SONNET.id, b["model"].asText())
        assertEquals(1, b["messages"][0]["content"].size())
    }
}
