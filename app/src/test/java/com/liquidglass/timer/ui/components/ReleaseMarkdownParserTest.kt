package com.liquidglass.timer.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseMarkdownParserTest {

    @Test
    fun parseBlocks_handlesHeadingsBulletsNumberedQuotesCodeAndDividers() {
        val md = """
            ## 주요 변경 사항

            - **웨어러블**: `5초` 반복 진동 지원
              - 하위 항목
            1. 첫 번째 단계
            2. 두 번째 단계

            > 참고 안내 문구입니다

            ---

            ```
            adb install app-release.apk
            ```

            일반 문단 텍스트
        """.trimIndent()

        val blocks = ReleaseMarkdownParser.parseBlocks(md)
        assertEquals(9, blocks.size)
        assertEquals(MarkdownBlock.Heading(2, "주요 변경 사항"), blocks[0])
        assertEquals(MarkdownBlock.BulletItem("**웨어러블**: `5초` 반복 진동 지원", indentLevel = 0), blocks[1])
        assertEquals(MarkdownBlock.BulletItem("하위 항목", indentLevel = 1), blocks[2])
        assertEquals(MarkdownBlock.NumberedItem("1", "첫 번째 단계", indentLevel = 0), blocks[3])
        assertEquals(MarkdownBlock.NumberedItem("2", "두 번째 단계", indentLevel = 0), blocks[4])
        assertEquals(MarkdownBlock.Quote("참고 안내 문구입니다"), blocks[5])
        assertEquals(MarkdownBlock.Divider, blocks[6])
        assertEquals(MarkdownBlock.CodeBlock("adb install app-release.apk"), blocks[7])
        assertEquals(MarkdownBlock.Paragraph("일반 문단 텍스트"), blocks[8])
    }

    @Test
    fun parseInline_handlesBoldCodeItalicStrikeLinksAndMathExpressions() {
        val spans = ReleaseMarkdownParser.parseInline(
            "**굵게** 일반 `v1.5.1` *기울임* ~~취소~~ [릴리즈](https://github.com/kimbad1992/eomddokddak)"
        )
        assertEquals(
            listOf(
                MarkdownInlineSpan.Bold("굵게"),
                MarkdownInlineSpan.Plain(" 일반 "),
                MarkdownInlineSpan.Code("v1.5.1"),
                MarkdownInlineSpan.Plain(" "),
                MarkdownInlineSpan.Italic("기울임"),
                MarkdownInlineSpan.Plain(" "),
                MarkdownInlineSpan.Strike("취소"),
                MarkdownInlineSpan.Plain(" "),
                MarkdownInlineSpan.Link("릴리즈", "https://github.com/kimbad1992/eomddokddak")
            ),
            spans
        )

        // Spaced asterisk in math stays plain text
        val math = ReleaseMarkdownParser.parseInline("3 * 4 = 12")
        assertTrue(math.size == 1 && math[0] == MarkdownInlineSpan.Plain("3 * 4 = 12"))
    }
}
