package app.unbuilt.ai

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64

class GeminiImageClientTest {
    private val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())
    private val b64 = Base64.getEncoder().encodeToString(png)

    @Test fun `request asks for text and image with size and aspect`() {
        val body = GeminiImageClient.requestBody("draw it", byteArrayOf(9), "16:9", "2K")
        val parts = body["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
        assertEquals("draw it", parts[0].jsonObject["text"]!!.jsonPrimitive.content)
        assertEquals("image/jpeg", parts[1].jsonObject["inline_data"]!!.jsonObject["mime_type"]!!.jsonPrimitive.content)
        val cfg = body["generationConfig"]!!.jsonObject
        assertEquals(listOf("TEXT", "IMAGE"), cfg["responseModalities"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("16:9", cfg["imageConfig"]!!.jsonObject["aspectRatio"]!!.jsonPrimitive.content)
        assertEquals("2K", cfg["imageConfig"]!!.jsonObject["imageSize"]!!.jsonPrimitive.content)
    }

    @Test fun `request without a reference has only the prompt`() {
        val parts = GeminiImageClient.requestBody("p", null, "1:1", "1K")["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
        assertEquals(1, parts.size)
    }

    @Test fun `parses camelCase and snake_case image parts`() {
        val camel = """{"candidates":[{"content":{"parts":[{"text":"Here you go"},{"inlineData":{"mimeType":"image/png","data":"$b64"}}]}}]}"""
        val img = GeminiImageClient.parse(camel)
        assertArrayEquals(png, img.bytes); assertEquals("image/png", img.mime); assertEquals("Here you go", img.caption)
        val snake = """{"candidates":[{"content":{"parts":[{"inline_data":{"mime_type":"image/jpeg","data":"$b64"}}]}}]}"""
        assertEquals("image/jpeg", GeminiImageClient.parse(snake).mime)
    }

    @Test fun `blocked prompts and safety stops become refusals`() {
        fun kind(json: String) = try { GeminiImageClient.parse(json); null } catch (e: AiException) { e.kind }
        assertEquals(AiException.Kind.REFUSED, kind("""{"promptFeedback":{"blockReason":"SAFETY"}}"""))
        assertEquals(AiException.Kind.REFUSED, kind("""{"candidates":[{"finishReason":"IMAGE_SAFETY","content":{"parts":[]}}]}"""))
        assertEquals(AiException.Kind.BAD_OUTPUT, kind("""{"candidates":[{"content":{"parts":[{"text":"no"}]}}]}"""))
        assertNull(kind("""{"candidates":[{"content":{"parts":[{"inlineData":{"data":"$b64"}}]}}]}"""))
    }
}
