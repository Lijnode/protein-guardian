package com.lorrey.proteinguardian;

import android.os.Bundle;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

final class ExportFiles {
    static final String MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    static final String FILE_PREFIX = "protein-guardian_";
    static final String[] HEADER = {"日期", "有效总时长（秒）", "最长连续时长（秒）", "暂停次数", "控制感受"};
    static final String SPREADSHEET = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";

    static final String SHEET = "xl/worksheets/sheet1.xml";
    static final String SHARED_STRINGS = "xl/sharedStrings.xml";
    record Part(String name, String xml) {}
    static final List<Part> LEGACY_PACKAGE_PARTS = List.of(
            new Part("[Content_Types].xml", """
                    <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                    <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                    <Default Extension="xml" ContentType="application/xml"/>
                    <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                    <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                    </Types>"""),
            new Part("_rels/.rels", relationships("officeDocument", "xl/workbook.xml")),
            new Part("xl/_rels/workbook.xml.rels", relationships("worksheet", "worksheets/sheet1.xml")),
            new Part("xl/workbook.xml", "<workbook xmlns=\"" + SPREADSHEET + "\" xmlns:r=\"" + REL
                    + "\"><sheets><sheet name=\"训练记录\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>")
    );

    static final List<Part> PACKAGE_PARTS = List.of(
            new Part("[Content_Types].xml", LEGACY_PACKAGE_PARTS.get(0).xml().replace("</Types>",
                    "    <Override PartName=\"/xl/sharedStrings.xml\" "
                            + "ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml\"/>\n"
                            + "</Types>")),
            LEGACY_PACKAGE_PARTS.get(1),
            new Part("xl/_rels/workbook.xml.rels", LEGACY_PACKAGE_PARTS.get(2).xml().replace("</Relationships>",
                    "<Relationship Id=\"rId2\" Type=\"" + REL + "/sharedStrings\" Target=\"sharedStrings.xml\"/>"
                            + "</Relationships>")),
            LEGACY_PACKAGE_PARTS.get(3)
    );

    static List<String> recordKey(LogRecord record) { return Arrays.asList(columns(record)); }

    record Request(String start, String end, String name) {
        Request(String start, String end) {
            this(start, end, FILE_PREFIX + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + ".xlsx");
        }

        String mime() {
            return MIME;
        }
        boolean includes(String date) {
            return start == null || date.compareTo(start) >= 0 && date.compareTo(end) <= 0;
        }
        void saveState(Bundle out) {
            out.putBoolean("export_pending", true);
            out.putString("export_start", start);
            out.putString("export_end", end);
            out.putString("export_name", name);
        }
        static Request fromState(Bundle state) {
            if (state == null || !state.getBoolean("export_pending")
                    || !state.getBoolean("export_xlsx", true)) return null;
            String start = state.getString("export_start");
            String end = state.getString("export_end");
            String name = state.getString("export_name");
            return name == null ? new Request(start, end) : new Request(start, end, name);
        }
    }

    private static String[] columns(LogRecord record) {
        return new String[]{record.date(), Long.toString(record.total() / 1000),
                Long.toString(record.longest() / 1000), Integer.toString(record.pauses()),
                record.feelingLabel()};
    }

    static void write(OutputStream stream, Request request, List<LogRecord> records) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(stream)) {
            for (Part part : PACKAGE_PARTS) entry(zip, part.name(), part.xml());
            zip.putNextEntry(new ZipEntry(SHEET));
            Writer out = new OutputStreamWriter(zip, StandardCharsets.UTF_8);
            Map<String, Integer> strings = new LinkedHashMap<>();
            out.write("<worksheet xmlns=\"" + SPREADSHEET + "\"><sheetData>");
            int row = 1;
            sheetRow(out, HEADER, row++, strings);
            for (LogRecord record : records) {
                if (request.includes(record.date())) sheetRow(out, columns(record), row++, strings);
            }
            out.write("</sheetData></worksheet>");
            out.flush();
            zip.closeEntry();

            zip.putNextEntry(new ZipEntry(SHARED_STRINGS));
            out.write("<sst xmlns=\"" + SPREADSHEET + "\">");
            for (String value : strings.keySet()) out.write("<si><t>" + xml(value) + "</t></si>");
            out.write("</sst>");
            out.flush();
            zip.closeEntry();
        }
    }

    private static String relationships(String type, String target) {
        return "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"" + REL + "/" + type + "\" Target=\"" + target
                + "\"/></Relationships>";
    }

    private static void entry(ZipOutputStream zip, String path, String data) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(data.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    static String cellReference(int row, int column) {
        return String.valueOf((char)('A' + column)) + row;
    }

    private static void sheetRow(Writer out, String[] columns, int row, Map<String, Integer> strings) throws IOException {
        out.write("<row r=\"" + row + "\">");
        for (int i = 0; i < columns.length; i++) {
            String reference = cellReference(row, i);
            if (row > 1 && i >= 1 && i <= 3) {
                out.write("<c r=\"" + reference + "\"><v>" + columns[i] + "</v></c>");
            } else {
                int index = strings.computeIfAbsent(columns[i], value -> strings.size());
                out.write("<c r=\"" + reference + "\" t=\"s\"><v>" + index + "</v></c>");
            }
        }
        out.write("</row>");
    }

    private static String xml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
