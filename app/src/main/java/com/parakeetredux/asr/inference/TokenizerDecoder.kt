package com.parakeetredux.asr.inference

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Decodes Parakeet Redux token IDs using HuggingFace `tokenizer.json`
 * (BPE + Metaspace `▁` + byte_fallback).
 */
class TokenizerDecoder private constructor(
    private val idToToken: Array<String?>,
    private val specialIds: Set<Int>
) {
    fun decode(tokenIds: IntArray, skipSpecialTokens: Boolean = true): String {
        if (tokenIds.isEmpty()) return ""
        val bytesOut = ByteArrayOutputStream()

        fun flushBytes(sb: StringBuilder) {
            if (bytesOut.size() > 0) {
                sb.append(bytesOut.toByteArray().toString(Charsets.UTF_8))
                bytesOut.reset()
            }
        }

        val sb = StringBuilder()
        for (id in tokenIds) {
            if (id < 0 || id >= idToToken.size) continue
            if (skipSpecialTokens && id in specialIds) continue
            val tok = idToToken[id] ?: continue

            if (tok.length == 6 && tok.startsWith("<0x") && tok.endsWith(">")) {
                val byteVal = tok.substring(3, 5).toIntOrNull(16)
                if (byteVal != null) {
                    bytesOut.write(byteVal)
                    continue
                }
            }
            flushBytes(sb)
            sb.append(tok.replace('\u2581', ' '))
        }
        flushBytes(sb)
        return sb.toString().trimStart()
    }

    companion object {
        private const val BLANK_ID = 8192
        private const val EOS_ID = 3

        fun fromFile(file: File): TokenizerDecoder {
            return fromJsonString(file.readText(Charsets.UTF_8))
        }

        fun fromJsonString(jsonText: String): TokenizerDecoder {
            val root = JSONObject(jsonText)
            val model = root.getJSONObject("model")
            val vocab = model.getJSONObject("vocab")

            var maxId = vocab.length() - 1
            val keys = vocab.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val id = vocab.getInt(k)
                if (id > maxId) maxId = id
            }

            val idToToken = arrayOfNulls<String>(maxId + 1)
            val vocabKeys = vocab.keys()
            while (vocabKeys.hasNext()) {
                val k = vocabKeys.next()
                val id = vocab.getInt(k)
                if (id in idToToken.indices) {
                    idToToken[id] = k
                }
            }

            val specialIds = HashSet<Int>()
            specialIds.add(BLANK_ID)
            specialIds.add(EOS_ID)

            val added = root.optJSONArray("added_tokens")
            if (added != null) {
                for (i in 0 until added.length()) {
                    val item = added.getJSONObject(i)
                    val id = item.getInt("id")
                    val content = item.getString("content")
                    val isSpecial = item.optBoolean("special", false)
                    if (id in idToToken.indices && idToToken[id] == null) {
                        idToToken[id] = content
                    }
                    if (isSpecial) {
                        specialIds.add(id)
                    }
                }
            }

            return TokenizerDecoder(idToToken, specialIds)
        }
    }
}
