package com.whyun.witv.data.parser;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.xmlpull.v1.XmlPullParserException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.TimeZone;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
public class EpgParserTest {

    private EpgParser parser;

    @Before
    public void setUp() {
        parser = new EpgParser();
    }

    private InputStream toStream(String xml) {
        return new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    public void parseSingleProgramme() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<tv>\n"
                + "  <programme start=\"20240101120000 +0800\" stop=\"20240101130000 +0800\" channel=\"cctv1\">\n"
                + "    <title>新闻联播</title>\n"
                + "    <desc>每日新闻节目</desc>\n"
                + "  </programme>\n"
                + "</tv>";

        List<EpgParser.EpgProgramData> programs = parser.parse(toStream(xml));

        assertEquals(1, programs.size());
        EpgParser.EpgProgramData p = programs.get(0);
        assertEquals("cctv1", p.channelId);
        assertEquals("新闻联播", p.title);
        assertEquals("每日新闻节目", p.description);
        assertTrue(p.startTime > 0);
        assertTrue(p.endTime > p.startTime);
    }

    @Test
    public void parseMultipleProgrammes() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<tv>\n"
                + "  <programme start=\"20240101120000 +0800\" stop=\"20240101130000 +0800\" channel=\"cctv1\">\n"
                + "    <title>节目A</title>\n"
                + "  </programme>\n"
                + "  <programme start=\"20240101130000 +0800\" stop=\"20240101140000 +0800\" channel=\"cctv1\">\n"
                + "    <title>节目B</title>\n"
                + "  </programme>\n"
                + "  <programme start=\"20240101120000 +0800\" stop=\"20240101133000 +0800\" channel=\"cctv2\">\n"
                + "    <title>节目C</title>\n"
                + "  </programme>\n"
                + "</tv>";

        List<EpgParser.EpgProgramData> programs = parser.parse(toStream(xml));

        assertEquals(3, programs.size());
        assertEquals("节目A", programs.get(0).title);
        assertEquals("节目B", programs.get(1).title);
        assertEquals("节目C", programs.get(2).title);
        assertEquals("cctv1", programs.get(0).channelId);
        assertEquals("cctv2", programs.get(2).channelId);
    }

    @Test
    public void parseTimeWithTimezone() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<tv>\n"
                + "  <programme start=\"20240101040000 +0000\" stop=\"20240101050000 +0000\" channel=\"bbc1\">\n"
                + "    <title>Morning News</title>\n"
                + "  </programme>\n"
                + "</tv>";

        List<EpgParser.EpgProgramData> programs = parser.parse(toStream(xml));

        assertEquals(1, programs.size());
        EpgParser.EpgProgramData p = programs.get(0);
        assertEquals("bbc1", p.channelId);
        long duration = p.endTime - p.startTime;
        assertEquals(3600_000, duration); // 1 hour
    }

    @Test
    public void parseProgrammeWithoutDescription() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<tv>\n"
                + "  <programme start=\"20240101100000 +0800\" stop=\"20240101110000 +0800\" channel=\"ch1\">\n"
                + "    <title>仅标题</title>\n"
                + "  </programme>\n"
                + "</tv>";

        List<EpgParser.EpgProgramData> programs = parser.parse(toStream(xml));

        assertEquals(1, programs.size());
        assertEquals("仅标题", programs.get(0).title);
        assertEquals("", programs.get(0).description);
    }

    @Test
    public void skipProgrammeWithMissingChannel() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<tv>\n"
                + "  <programme start=\"20240101100000 +0800\" stop=\"20240101110000 +0800\">\n"
                + "    <title>无频道ID</title>\n"
                + "  </programme>\n"
                + "  <programme start=\"20240101100000 +0800\" stop=\"20240101110000 +0800\" channel=\"valid\">\n"
                + "    <title>有效节目</title>\n"
                + "  </programme>\n"
                + "</tv>";

        List<EpgParser.EpgProgramData> programs = parser.parse(toStream(xml));

        assertEquals(1, programs.size());
        assertEquals("valid", programs.get(0).channelId);
    }

    @Test
    public void skipProgrammeWithMissingStartTime() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<tv>\n"
                + "  <programme stop=\"20240101110000 +0800\" channel=\"ch1\">\n"
                + "    <title>缺少开始时间</title>\n"
                + "  </programme>\n"
                + "</tv>";

        List<EpgParser.EpgProgramData> programs = parser.parse(toStream(xml));
        assertTrue(programs.isEmpty());
    }

    @Test
    public void skipProgrammeWithMissingStopTime() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<tv>\n"
                + "  <programme start=\"20240101100000 +0800\" channel=\"ch1\">\n"
                + "    <title>缺少结束时间</title>\n"
                + "  </programme>\n"
                + "</tv>";

        List<EpgParser.EpgProgramData> programs = parser.parse(toStream(xml));
        assertTrue(programs.isEmpty());
    }

    @Test
    public void parseEmptyTvElement() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<tv></tv>";

        List<EpgParser.EpgProgramData> programs = parser.parse(toStream(xml));
        assertTrue(programs.isEmpty());
    }

    @Test
    public void parseProgrammeWithNegativeTimezone() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<tv>\n"
                + "  <programme start=\"20240101120000 -0500\" stop=\"20240101130000 -0500\" channel=\"est\">\n"
                + "    <title>Eastern Time Show</title>\n"
                + "  </programme>\n"
                + "</tv>";

        List<EpgParser.EpgProgramData> programs = parser.parse(toStream(xml));

        assertEquals(1, programs.size());
        assertEquals("Eastern Time Show", programs.get(0).title);
        assertTrue(programs.get(0).endTime > programs.get(0).startTime);
    }

    @Test
    public void differentChannelsAreParsedSeparately() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<tv>\n"
                + "  <programme start=\"20240101080000 +0800\" stop=\"20240101090000 +0800\" channel=\"ch_a\">\n"
                + "    <title>频道A节目</title>\n"
                + "  </programme>\n"
                + "  <programme start=\"20240101080000 +0800\" stop=\"20240101093000 +0800\" channel=\"ch_b\">\n"
                + "    <title>频道B节目</title>\n"
                + "  </programme>\n"
                + "</tv>";

        List<EpgParser.EpgProgramData> programs = parser.parse(toStream(xml));

        assertEquals(2, programs.size());
        assertEquals("ch_a", programs.get(0).channelId);
        assertEquals("ch_b", programs.get(1).channelId);
    }

    // --- parseFull / channel element tests ---

    @Test
    public void parseFullWithChannels() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<tv>\n"
                + "  <channel id=\"cctv1\">\n"
                + "    <display-name>CCTV-1 综合</display-name>\n"
                + "  </channel>\n"
                + "  <channel id=\"cctv2\">\n"
                + "    <display-name>CCTV-2 财经</display-name>\n"
                + "  </channel>\n"
                + "  <programme start=\"20240101120000 +0800\" stop=\"20240101130000 +0800\" channel=\"cctv1\">\n"
                + "    <title>新闻联播</title>\n"
                + "  </programme>\n"
                + "</tv>";

        EpgParser.ParseResult result = parser.parseFull(toStream(xml));

        assertEquals(2, result.channels.size());
        assertEquals("cctv1", result.channels.get(0).channelId);
        assertEquals("CCTV-1 综合", result.channels.get(0).displayName);
        assertEquals("cctv2", result.channels.get(1).channelId);
        assertEquals("CCTV-2 财经", result.channels.get(1).displayName);

        assertEquals(1, result.programs.size());
        assertEquals("新闻联播", result.programs.get(0).title);
    }

    @Test
    public void parseFullWithNoChannels() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<tv>\n"
                + "  <programme start=\"20240101120000 +0800\" stop=\"20240101130000 +0800\" channel=\"ch1\">\n"
                + "    <title>节目A</title>\n"
                + "  </programme>\n"
                + "</tv>";

        EpgParser.ParseResult result = parser.parseFull(toStream(xml));

        assertTrue(result.channels.isEmpty());
        assertEquals(1, result.programs.size());
    }

    @Test
    public void parseFullSkipsChannelWithoutId() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<tv>\n"
                + "  <channel>\n"
                + "    <display-name>No ID Channel</display-name>\n"
                + "  </channel>\n"
                + "  <channel id=\"valid\">\n"
                + "    <display-name>Valid Channel</display-name>\n"
                + "  </channel>\n"
                + "</tv>";

        EpgParser.ParseResult result = parser.parseFull(toStream(xml));

        assertEquals(1, result.channels.size());
        assertEquals("valid", result.channels.get(0).channelId);
        assertEquals("Valid Channel", result.channels.get(0).displayName);
    }

    @Test
    public void parseFullChannelWithoutDisplayName() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<tv>\n"
                + "  <channel id=\"ch1\">\n"
                + "  </channel>\n"
                + "</tv>";

        EpgParser.ParseResult result = parser.parseFull(toStream(xml));

        assertEquals(1, result.channels.size());
        assertEquals("ch1", result.channels.get(0).channelId);
        assertEquals("", result.channels.get(0).displayName);
    }

    @Test
    public void parseStillWorksAfterParseFullAdded() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<tv>\n"
                + "  <channel id=\"cctv1\">\n"
                + "    <display-name>CCTV-1</display-name>\n"
                + "  </channel>\n"
                + "  <programme start=\"20240101120000 +0800\" stop=\"20240101130000 +0800\" channel=\"cctv1\">\n"
                + "    <title>节目X</title>\n"
                + "  </programme>\n"
                + "</tv>";

        List<EpgParser.EpgProgramData> programs = parser.parse(toStream(xml));

        assertEquals(1, programs.size());
        assertEquals("cctv1", programs.get(0).channelId);
        assertEquals("节目X", programs.get(0).title);
    }

    @Test
    public void compactAndFormattedXmlPreserveAdjacentElements() throws Exception {
        String xml = "<tv>"
                + "<channel id=\"first\"><display-name>First</display-name><icon src=\"a\"/></channel>"
                + "<channel><display-name>No ID</display-name><icon src=\"b\"/></channel>"
                + "<channel id=\"second\"><display-name>Second</display-name></channel>"
                + "<channel id=\"empty\"/>"
                + "<programme start=\"20240101120000 +0800\" stop=\"20240101130000 +0800\"><title>Missing channel</title></programme>"
                + "<programme channel=\"first\" start=\"20240101120000 +0800\"><title>Missing stop</title></programme>"
                + "<programme channel=\"first\" start=\"invalid\" stop=\"20240101130000 +0800\"><title>Bad time</title></programme>"
                + "<programme channel=\"first\" start=\"20240101120000 +0800\" stop=\"20240101130000 +0800\"><title>Valid 1</title></programme>"
                + "<programme channel=\"second\" start=\"20240101120000 +0800\" stop=\"20240101130000 +0800\"><title>Valid 2</title></programme>"
                + "</tv>";
        for (String input : new String[]{xml, xml.replace("><", ">\n<")}) {
            EpgParser.ParseResult result = parser.parseFull(toStream(input));
            assertEquals(3, result.channels.size());
            assertEquals("first", result.channels.get(0).channelId);
            assertEquals("First", result.channels.get(0).displayName);
            assertEquals("second", result.channels.get(1).channelId);
            assertEquals("Second", result.channels.get(1).displayName);
            assertEquals("empty", result.channels.get(2).channelId);
            assertEquals("", result.channels.get(2).displayName);
            assertEquals(2, result.programs.size());
            assertEquals("Valid 1", result.programs.get(0).title);
            assertEquals("Valid 2", result.programs.get(1).title);
        }
    }

    @Test
    public void nestedElementsDoNotConsumeSiblingsOrReplaceMetadata() throws Exception {
        String xml = "<tv>"
                + "<channel id=\"first\"><extension><display-name>Ignore</display-name></extension>"
                + "<display-name>First <b>HD</b> TV</display-name><extension><channel id=\"nested\"/></extension></channel>"
                + "<channel id=\"second\"><display-name>Second</display-name></channel>"
                + "<programme channel=\"first\" start=\"20240101120000 +0000\" stop=\"20240101130000 +0000\">"
                + "<title>Good <b>news</b> today</title>"
                + "<extension><title>Ignore</title><programme/></extension>"
                + "<desc>Show <i>description</i> here</desc></programme>"
                + "<programme channel=\"second\" start=\"20240101120000 +0000\" stop=\"20240101130000 +0000\"><title>Next</title></programme>"
                + "</tv>";
        EpgParser.ParseResult result = parser.parseFull(toStream(xml));
        assertEquals(2, result.channels.size());
        assertEquals("First HD TV", result.channels.get(0).displayName);
        assertEquals("Second", result.channels.get(1).displayName);
        assertEquals(2, result.programs.size());
        assertEquals("Good news today", result.programs.get(0).title);
        assertEquals("Show description here", result.programs.get(0).description);
        assertEquals("Next", result.programs.get(1).title);
    }

    private String programme(String channel, String start, String stop) {
        return "<programme channel=\"" + channel + "\" start=\"" + start
                + "\" stop=\"" + stop + "\"><title>" + channel + "</title></programme>";
    }

    @Test
    public void omittedTimezoneMeansUtcRegardlessOfDeviceTimezone() throws Exception {
        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
            String xml = "<tv>"
                    + programme("implicit", "20240229120000", "20240229130000")
                    + programme("utc", "20240229120000 +0000", "20240229130000 +0000")
                    + programme("offset", "20240229173000 +0530", "20240229183000 +0530")
                    + programme("negative", "20240229063000-0530", "20240229073000-0530")
                    + programme("named", "20240229120000 UTC", "20240229130000 GMT")
                    + programme("bst", "20240229130000 BST", "20240229140000 BST")
                    + "</tv>";
            List<EpgParser.EpgProgramData> programs = parser.parse(toStream(xml));
            assertEquals(6, programs.size());
            for (EpgParser.EpgProgramData p : programs) {
                assertEquals(1709208000000L, p.startTime); // 2024-02-29 12:00 UTC
                assertEquals(3_600_000L, p.endTime - p.startTime);
            }
        } finally {
            TimeZone.setDefault(original);
        }
    }

    @Test
    public void rejectsMalformedTimestampsWithoutLosingValidSiblings() throws Exception {
        String[] invalid = {
                "20240230120000", "20230229120000", "20240101990000 +0000",
                "20240101126000 +0000", "20240101120060 +0000", "20240101120000 +2460",
                "20240101120000 +0860", "20240101120000 +0800junk",
                "20240101120000 +080", "20240101120000 UNKNOWN", "2024010112",
                "2024010112000a +0000"
        };
        StringBuilder xml = new StringBuilder("<tv>");
        for (String time : invalid) {
            xml.append(programme("bad-start", time, "20240101130000 +0000"));
            xml.append(programme("bad-stop", "20240101120000 +0000", time));
            xml.append(programme("valid", "20240101120000 +0000", "20240101130000 +0000"));
        }
        xml.append("</tv>");
        List<EpgParser.EpgProgramData> programs = parser.parse(toStream(xml.toString()));
        assertEquals(invalid.length, programs.size());
        for (EpgParser.EpgProgramData program : programs) {
            assertEquals("valid", program.channelId);
        }
    }
}
