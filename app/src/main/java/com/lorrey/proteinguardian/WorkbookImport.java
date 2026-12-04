package com.lorrey.proteinguardian;

import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class WorkbookImport {
    private static final int MAX_BYTES = 16 * 1024 * 1024;

    static final class FormatError extends IOException {
        FormatError(String message) { super(message); }
    }

    record Preview(String name, List<LogRecord> records, List<Integer> invalidRows) {}

    static Preview read(File cache, String name, InputStream source) throws Exception {
        if (source == null) throw new FormatError("无法打开所选文件。");
        try (source) {
            File file = File.createTempFile("guardian-import-", ".xlsx", cache);
            try {
                try (FileOutputStream output = new FileOutputStream(file)) {
                    byte[] buffer = new byte[8192];
                    int count, size = 0;
                    while ((count = source.read(buffer)) != -1) {
                        size += count;
                        if (size > MAX_BYTES) throw new FormatError("文件太大，请按日期范围分批导出。");
                        output.write(buffer, 0, count);
                    }
                }
                try (ZipFile zip = new ZipFile(file)) {
                    boolean shared = zip.getEntry(ExportFiles.SHARED_STRINGS) != null;
                    List<ExportFiles.Part> packageParts = shared ? ExportFiles.PACKAGE_PARTS
                            : ExportFiles.LEGACY_PACKAGE_PARTS;
                    if (zip.size() != packageParts.size() + (shared ? 2 : 1)) throw invalid();
                    for (ExportFiles.Part part : packageParts) {
                        byte[] contents = part(zip, part.name(), 8192);
                        if (!java.util.Arrays.equals(contents, part.xml().getBytes(StandardCharsets.UTF_8))) throw invalid();
                    }
                    List<String> strings = shared ? sharedStrings(part(zip, ExportFiles.SHARED_STRINGS, MAX_BYTES)) : null;
                    return sheet(name, part(zip, ExportFiles.SHEET, MAX_BYTES), strings);
                }
            } finally {
                file.delete();
            }
        }
    }

    private static byte[] part(ZipFile zip, String name, int limit) throws IOException {
        ZipEntry entry = zip.getEntry(name);
        if (entry == null || entry.isDirectory() || entry.getSize() < 0 || entry.getSize() > limit) throw invalid();
        try (InputStream stream = zip.getInputStream(entry)) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream((int)entry.getSize());
            CRC32 checksum = new CRC32();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = stream.read(buffer)) != -1) {
                if (bytes.size() + count > entry.getSize()) throw invalid();
                bytes.write(buffer, 0, count);
                checksum.update(buffer, 0, count);
            }
            if (bytes.size() != entry.getSize() || checksum.getValue() != entry.getCrc()) throw invalid();
            return bytes.toByteArray();
        }
    }

    private static XmlPullParser parser(byte[] bytes) throws Exception {
        XmlPullParser parser = Xml.newPullParser();
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
        parser.setInput(new ByteArrayInputStream(bytes), "UTF-8");
        return parser;
    }

    private static List<String> sharedStrings(byte[] bytes) throws Exception {
        XmlPullParser parser = parser(bytes);
        tag(parser, "sst", 0);
        List<String> strings = new ArrayList<>();
        while (parser.nextTag() == XmlPullParser.START_TAG) {
            parser.require(XmlPullParser.START_TAG, ExportFiles.SPREADSHEET, "si");
            if (parser.getAttributeCount() != 0) throw invalid();
            tag(parser, "t", 0);
            strings.add(parser.nextText());
            end(parser, "si");
        }
        parser.require(XmlPullParser.END_TAG, ExportFiles.SPREADSHEET, "sst");
        if (parser.next() != XmlPullParser.END_DOCUMENT) throw invalid();
        return strings;
    }

    private static Preview sheet(String name, byte[] bytes, List<String> strings) throws Exception {
        XmlPullParser parser = parser(bytes);
        boolean shared = strings != null;
        tag(parser, "worksheet", 0);
        tag(parser, "sheetData", 0);
        List<LogRecord> rows = new ArrayList<>();
        List<Integer> invalid = new ArrayList<>();
        int line = 0;
        while (parser.nextTag() == XmlPullParser.START_TAG) {
            parser.require(XmlPullParser.START_TAG, ExportFiles.SPREADSHEET, "row");
            if (parser.getAttributeCount() != (shared ? 1 : 0)) throw invalid();
            int row = line + 1;
            if (shared && !Integer.toString(row).equals(parser.getAttributeValue("", "r"))) throw invalid();
            String[] cells = new String[ExportFiles.HEADER.length];
            for (int col = 0; col < cells.length; col++) {
                boolean numeric = line > 0 && col >= 1 && col <= 3;
                int attributes = (numeric ? 0 : 1) + (shared ? 1 : 0);
                tag(parser, "c", attributes);
                if (shared && !ExportFiles.cellReference(row, col).equals(parser.getAttributeValue("", "r"))) throw invalid();
                if (numeric || shared) {
                    if (!numeric && !"s".equals(parser.getAttributeValue("", "t"))) throw invalid();
                    tag(parser, "v", 0);
                    String value = parser.nextText();
                    cells[col] = numeric ? value : sharedValue(strings, value);
                } else {
                    if (!"inlineStr".equals(parser.getAttributeValue("", "t"))) throw invalid();
                    tag(parser, "is", 0);
                    tag(parser, "t", 0);
                    cells[col] = parser.nextText();
                    end(parser, "is");
                }
                end(parser, "c");
            }
            end(parser, "row");
            if (++line == 1) {
                if (!java.util.Arrays.equals(cells, ExportFiles.HEADER)) throw invalid();
            } else {
                try {
                    rows.add(record(cells));
                } catch (RuntimeException badRow) {
                    invalid.add(line);
                }
            }
        }
        if (line == 0) throw invalid();
        parser.require(XmlPullParser.END_TAG, ExportFiles.SPREADSHEET, "sheetData");
        end(parser, "worksheet");
        if (parser.next() != XmlPullParser.END_DOCUMENT) throw invalid();
        return new Preview(name, rows, invalid);
    }

    private static String sharedValue(List<String> strings, String value) throws FormatError {
        try {
            return strings.get(Integer.parseInt(value));
        } catch (NumberFormatException | IndexOutOfBoundsException malformed) {
            throw invalid();
        }
    }

    private static void tag(XmlPullParser parser, String name, int attributes) throws Exception {
        parser.nextTag();
        parser.require(XmlPullParser.START_TAG, ExportFiles.SPREADSHEET, name);
        if (parser.getAttributeCount() != attributes) throw invalid();
    }

    private static void end(XmlPullParser parser, String name) throws Exception {
        parser.nextTag();
        parser.require(XmlPullParser.END_TAG, ExportFiles.SPREADSHEET, name);
    }

    private static LogRecord record(String[] cells) {
        LocalDate day = LocalDate.parse(cells[0]);
        long total = Math.multiplyExact(Long.parseLong(cells[1]), 1000);
        long longest = Math.multiplyExact(Long.parseLong(cells[2]), 1000);
        int pauses = Integer.parseInt(cells[3]);
        String feeling = switch (cells[4]) {
            case "较难" -> "DIFFICULT";
            case "一般" -> "NORMAL";
            case "较好" -> "GOOD";
            default -> throw new IllegalArgumentException();
        };
        if (day.getYear() < 1000 || day.isAfter(LocalDate.now()) || longest < 1000
                || total < longest || pauses < 0) throw new IllegalArgumentException();
        long now = System.currentTimeMillis();
        return new LogRecord(UUID.randomUUID().toString(), day.toString(),
                total, longest, pauses, feeling, "IMPORT", now, now, false);
    }

    static List<LogRecord> additions(List<LogRecord> incoming, List<LogRecord> existing) {
        Map<List<String>, Integer> remaining = new HashMap<>();
        for (LogRecord row : existing) remaining.merge(ExportFiles.recordKey(row), 1, Integer::sum);
        List<LogRecord> added = new ArrayList<>();
        for (LogRecord row : incoming) {
            List<String> key = ExportFiles.recordKey(row);
            int count = remaining.getOrDefault(key, 0);
            if (count == 0) added.add(row);
            else remaining.put(key, count - 1);
        }
        return added;
    }

    private static FormatError invalid() {
        return new FormatError("请选择本 App 导出的 XLSX 文件。");
    }
}
