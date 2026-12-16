package com.parakeetredux.asr.inference

import org.junit.Assert.assertEquals
import org.junit.Test

class TokenizerDecoderTest {

    @Test
    fun `decode handles metaspace, special tokens, repeated tokens, and byte fallback`() {
        val json = """
            {
              "added_tokens": [
                {"id": 0, "content": "<unk>", "special": true},
                {"id": 2, "content": "<pad>", "special": true},
                {"id": 3, "content": "<|endoftext|>", "special": false}
              ],
              "model": {
                "vocab": {
                  "<unk>": 0,
                  "<pad>": 2,
                  "<|endoftext|>": 3,
                  "\u2581hello": 10,
                  "\u2581world": 11,
                  "l": 12,
                  "<0xC3>": 13,
                  "<0xA9>": 14
                }
              }
            }
        """.trimIndent()

        val decoder = TokenizerDecoder.fromJsonString(json)
        // Includes blank (8192), special <pad> (2), repeated token 12 ("ll"), and UTF-8 bytes for "é"
        val ids = intArrayOf(2, 10, 8192, 11, 12, 12, 13, 14, 3)
        val text = decoder.decode(ids, skipSpecialTokens = true)
        assertEquals("hello worldllé", text)
    }
}
