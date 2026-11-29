package com.totp.project.ui.i18n

import com.totp.project.security.SettingsStore
import java.util.concurrent.ConcurrentHashMap

/**
 * 运行期文案翻译。以简体中文原文为键，按当前界面语言查表；
 * 未命中的条目回退英文，再回退中文原文。带 ${...} 模板的条目用正则匹配后填回。
 */
object Tr {

    private val cache = ConcurrentHashMap<String, String>()
    private val templates by lazy { buildTemplates() }

    fun currentLanguage(): String = SettingsStore.settings.value.language

    fun s(text: String): String = s(currentLanguage(), text)

    fun s(language: String, text: String): String {
        if (language == "zh-CN" || text.isBlank()) return text
        val key = language + "\u0000" + text
        cache[key]?.let { return it }
        val result = direct(language, text)
            ?: templateLookup(language, text)
            ?: (EN[text] ?: text)
        if (cache.size < 4096) cache[key] = result
        return result
    }

    private fun direct(language: String, text: String): String? = when (language) {
        "zh-TW" -> ZH_TW[text]
        "en" -> EN[text]
        "ja" -> JA[text]
        "ko" -> KO[text]
        "ru" -> RU[text]
        "fr" -> FR[text]
        "de" -> DE[text]
        "es" -> ES[text]
        "hak" -> HAK[text]
        else -> null
    }

    private fun table(language: String): Map<String, String>? = when (language) {
        "zh-TW" -> ZH_TW
        "ja" -> JA
        "ko" -> KO
        "ru" -> RU
        "fr" -> FR
        "de" -> DE
        "es" -> ES
        "hak" -> HAK
        else -> null
    }

    private class Template(val regex: Regex, val key: String)

    private fun buildTemplates(): List<Template> =
        EN.keys.filter { it.contains("\${") && it.length <= 240 }.mapNotNull { key ->
            runCatching { buildOne(key) }.getOrNull()
        }

    private fun buildOne(key: String): Template {
            val sb = StringBuilder("^")
            var i = 0
            while (i < key.length) {
                if (key.startsWith("\${", i)) {
                    val end = key.indexOf('}', i + 2)
                    if (end > i) {
                        sb.append("(.+?)")
                        i = end + 1
                    } else {
                        // 未闭合的模板标记（历史脏数据）：按普通字符处理，绝不让下标回退成死循环
                        sb.append("\\$")
                        i += 1
                    }
                } else {
                    val c = key[i]
                    if (c in "\\.^$|?*+()[]{}") sb.append('\\')
                    sb.append(c)
                    i++
                }
            }
            sb.append('$')
            return Template(Regex(sb.toString()), key)
    }

    private fun templateLookup(language: String, text: String): String? {
        if (text.length > 300) return null
        val target = table(language) ?: return null
        for (t in templates) {
            val m = t.regex.matchEntire(text) ?: continue
            val translated: String = (target[t.key] ?: (if (language != "en") EN[t.key] else null))
                ?: continue
            val groups = m.groupValues.drop(1)
            return fill(translated, groups)
        }
        return null
    }

    private fun fill(target: String, groups: List<String>): String {
        val sb = StringBuilder()
        var i = 0
        var g = 0
        while (i < target.length) {
            if (target.startsWith("\${", i)) {
                val end = target.indexOf('}', i)
                if (end > i) {
                    if (g < groups.size) sb.append(groups[g])
                    g++
                    i = end + 1
                } else {
                    sb.append(target[i]); i++
                }
            } else {
                sb.append(target[i]); i++
            }
        }
        return sb.toString()
    }
}
