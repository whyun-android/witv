package com.whyun.witv.data.parser;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.io.InputStream;
import java.text.ParseException;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Date;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parser for XMLTV format EPG data.
 */
public class EpgParser {

    private static final String CHARSET_UTF8 = "UTF-8";
    private static final Pattern XMLTV_TIME = Pattern.compile(
            "([0-9]{14})(?:\\s*([+-][0-9]{4}|UTC|GMT|BST))?");

    /**
     * Parsed EPG program data.
     */
    public static class EpgProgramData {
        public String channelId;
        public String title;
        public String description;
        public long startTime;
        public long endTime;

        public EpgProgramData(String channelId, String title, String description,
                              long startTime, long endTime) {
            this.channelId = channelId;
            this.title = title;
            this.description = description;
            this.startTime = startTime;
            this.endTime = endTime;
        }
    }

    /**
     * XMLTV channel mapping: channelId -> displayName.
     */
    public static class EpgChannelData {
        public String channelId;
        public String displayName;

        public EpgChannelData(String channelId, String displayName) {
            this.channelId = channelId;
            this.displayName = displayName;
        }
    }

    /**
     * Combined parse result containing both channel mappings and programs.
     */
    public static class ParseResult {
        public List<EpgChannelData> channels;
        public List<EpgProgramData> programs;

        public ParseResult(List<EpgChannelData> channels, List<EpgProgramData> programs) {
            this.channels = channels;
            this.programs = programs;
        }
    }

    /**
     * Parses XMLTV EPG data from an input stream.
     *
     * @param inputStream The XML input stream
     * @return List of EpgProgramData
     * @throws XmlPullParserException if XML parsing fails
     * @throws IOException if reading fails
     */
    public List<EpgProgramData> parse(InputStream inputStream)
            throws XmlPullParserException, IOException {
        return parseFull(inputStream).programs;
    }

    /**
     * Parses XMLTV EPG data including channel mappings.
     *
     * @param inputStream The XML input stream
     * @return ParseResult with channels and programs
     * @throws XmlPullParserException if XML parsing fails
     * @throws IOException if reading fails
     */
    public ParseResult parseFull(InputStream inputStream)
            throws XmlPullParserException, IOException {
        List<EpgChannelData> channels = new ArrayList<>();
        List<EpgProgramData> programs = new ArrayList<>();

        XmlPullParser parser = Xml.newPullParser();
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
        parser.setInput(inputStream, CHARSET_UTF8);

        int eventType = parser.getEventType();
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG) {
                if ("channel".equals(parser.getName())) {
                    EpgChannelData ch = parseChannel(parser);
                    if (ch != null) {
                        channels.add(ch);
                    }
                } else if ("programme".equals(parser.getName())) {
                    EpgProgramData program = parseProgramme(parser);
                    if (program != null) {
                        programs.add(program);
                    }
                }
            }
            eventType = parser.next();
        }

        return new ParseResult(channels, programs);
    }

    private EpgChannelData parseChannel(XmlPullParser parser)
            throws XmlPullParserException, IOException {
        int depth = parser.getDepth();
        String id = parser.getAttributeValue(null, "id");
        if (id == null || id.isEmpty()) {
            skipToEndTag(parser, depth);
            return null;
        }

        String displayName = "";
        int eventType = parser.next();
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG && parser.getDepth() == depth + 1
                    && "display-name".equals(parser.getName())) {
                displayName = readText(parser);
                break;
            } else if (eventType == XmlPullParser.END_TAG && parser.getDepth() == depth) {
                break;
            }
            eventType = parser.next();
        }
        skipToEndTag(parser, depth);

        return new EpgChannelData(id, displayName);
    }

    private EpgProgramData parseProgramme(XmlPullParser parser)
            throws XmlPullParserException, IOException {
        int depth = parser.getDepth();
        String channel = parser.getAttributeValue(null, "channel");
        String start = parser.getAttributeValue(null, "start");
        String stop = parser.getAttributeValue(null, "stop");

        if (channel == null || start == null || stop == null) {
            skipToEndTag(parser, depth);
            return null;
        }

        long startTime;
        long endTime;
        try {
            startTime = parseXmltvTime(start);
            endTime = parseXmltvTime(stop);
        } catch (ParseException e) {
            skipToEndTag(parser, depth);
            return null;
        }

        String title = "";
        String description = "";

        int eventType = parser.next();
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG && parser.getDepth() == depth + 1) {
                String tagName = parser.getName();
                if ("title".equals(tagName)) {
                    title = readText(parser);
                } else if ("desc".equals(tagName)) {
                    description = readText(parser);
                }
            } else if (eventType == XmlPullParser.END_TAG && parser.getDepth() == depth) {
                break;
            }
            eventType = parser.next();
        }

        return new EpgProgramData(channel, title, description, startTime, endTime);
    }

    private String readText(XmlPullParser parser) throws XmlPullParserException, IOException {
        StringBuilder sb = new StringBuilder();
        int depth = parser.getDepth();
        int eventType = parser.next();
        while (eventType != XmlPullParser.END_DOCUMENT
                && !(eventType == XmlPullParser.END_TAG && parser.getDepth() == depth)) {
            if (eventType == XmlPullParser.TEXT) {
                sb.append(parser.getText());
            }
            eventType = parser.next();
        }
        return sb.toString().trim();
    }

    // Leave the cursor on the enclosing element's END_TAG. The caller advances once.
    private void skipToEndTag(XmlPullParser parser, int depth)
            throws XmlPullParserException, IOException {
        int eventType = parser.getEventType();
        while (eventType != XmlPullParser.END_DOCUMENT
                && !(eventType == XmlPullParser.END_TAG && parser.getDepth() == depth)) {
            eventType = parser.next();
        }
    }

    /**
     * Parse full XMLTV programme timestamps; omitted timezone means UTC.
     * Numeric offsets and the XMLTV DTD's BST example are unambiguous.
     * Reject unknown abbreviations instead of silently treating them as UTC.
     */
    private long parseXmltvTime(String timeStr) throws ParseException {
        Matcher matcher = XMLTV_TIME.matcher(timeStr.trim());
        if (!matcher.matches()) {
            throw new ParseException("Invalid time format: " + timeStr, 0);
        }

        String datePart = matcher.group(1);
        String tzPart = matcher.group(2);
        int offsetMinutes = 0;
        if ("BST".equals(tzPart)) {
            offsetMinutes = 60;
        } else if (tzPart != null && (tzPart.startsWith("+") || tzPart.startsWith("-"))) {
            int hours = Integer.parseInt(tzPart.substring(1, 3));
            int minutes = Integer.parseInt(tzPart.substring(3));
            if (hours > 23 || minutes > 59) {
                throw new ParseException("Invalid timezone offset: " + tzPart, 14);
            }
            offsetMinutes = (hours * 60 + minutes) * (tzPart.startsWith("-") ? -1 : 1);
        }

        SimpleDateFormat df = new SimpleDateFormat("yyyyMMddHHmmss", Locale.US);
        df.setLenient(false);
        df.setTimeZone(TimeZone.getTimeZone("UTC"));
        ParsePosition position = new ParsePosition(0);
        Date date = df.parse(datePart, position);
        if (date == null || position.getIndex() != datePart.length()) {
            throw new ParseException("Invalid date or time: " + timeStr, 0);
        }
        return date.getTime() - offsetMinutes * 60_000L;
    }
}
