package io.github.shajed99.straw.media

import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleConverterTest {

    @Test fun convertsCuesAndDropsHeaderNotesAndSettings() {
        val vtt = """
            WEBVTT
            Kind: captions
            Language: en

            STYLE
            ::cue { color: yellow }

            NOTE this is a comment
            with two lines

            intro
            00:01.000 --> 00:04.250 align:start position:0%
            Hello <c.colorE5E5E5>world</c>

            00:00:05.5 --> 00:01:07.000
            <v Roger>Second</v> line &amp; more
            <i>in italics</i>

        """.trimIndent()
        val expected = """
            1
            00:00:01,000 --> 00:00:04,250
            Hello world

            2
            00:00:05,500 --> 00:01:07,000
            Second line & more
            <i>in italics</i>


        """.trimIndent()
        assertEquals(expected, SubtitleConverter.vttToSrt(vtt))
    }

    @Test fun dropsWordTimestampsAndEmptyCues() {
        val vtt = "WEBVTT\r\n\r\n00:00:01.000 --> 00:00:02.000\r\n<00:00:01.200><c> </c>\r\n\r\n" +
            "00:00:02.000 --> 00:00:03.000\r\nab<00:00:02.500><c>cd</c>\r\n"
        assertEquals("1\n00:00:02,000 --> 00:00:03,000\nabcd\n\n", SubtitleConverter.vttToSrt(vtt))
    }

    @Test fun formatsTimes() {
        assertEquals("00:01:02,500", SubtitleConverter.srtTime("1:02.5"))
        assertEquals("01:02:03,456", SubtitleConverter.srtTime("01:02:03.456"))
        assertEquals("12:00:00,040", SubtitleConverter.srtTime("12:00:00,04"))
    }
}
