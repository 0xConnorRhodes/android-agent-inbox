package com.connor.agentinbox.data

sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullet(val text: String) : MdBlock
    data class Numbered(val text: String) : MdBlock
    data class Code(val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data object Rule : MdBlock
}

object Markdown {
    private const val FENCE = "```"
    fun parse(body: String): List<MdBlock> {
        val out = mutableListOf<MdBlock>()
        val lines = body.lines()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]; val t = line.trim()
            when {
                t.startsWith(FENCE) -> { val sb = StringBuilder(); i++; while (i < lines.size && !lines[i].trim().startsWith(FENCE)) { sb.appendLine(lines[i]); i++ }; out.add(MdBlock.Code(sb.toString().trimEnd())); i++ }
                t.isBlank() -> i++
                t.startsWith("### ") -> { out.add(MdBlock.Heading(3, t.drop(4))); i++ }
                t.startsWith("## ") -> { out.add(MdBlock.Heading(2, t.drop(3))); i++ }
                t.startsWith("# ") -> { out.add(MdBlock.Heading(1, t.drop(2))); i++ }
                t == "---" || t == "***" -> { out.add(MdBlock.Rule); i++ }
                t.startsWith("> ") -> { out.add(MdBlock.Quote(t.drop(2))); i++ }
                t.startsWith("- ") || t.startsWith("* ") -> { out.add(MdBlock.Bullet(t.drop(2))); i++ }
                t.matches(Regex("^\\d+[.)] .*")) -> { out.add(MdBlock.Numbered(t.replaceFirst(Regex("^\\d+[.)] "), ""))); i++ }
                else -> { val sb = StringBuilder(t); i++; while (i < lines.size && lines[i].isNotBlank() && !lines[i].trim().startsWith("#") && !lines[i].trim().startsWith("- ")) { sb.append(" ").append(lines[i].trim()); i++ }; out.add(MdBlock.Paragraph(sb.toString())) }
            }
        }
        return out
    }
}
