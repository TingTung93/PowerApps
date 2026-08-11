package org.commercialtracking;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.OutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class DocxWriter {
    private final StringBuilder body = new StringBuilder();
    private final java.util.List<byte[]> media = new java.util.ArrayList<byte[]>();
    private boolean landscape;

    public static final class Cell {
        final String text; final String secondary; final String tertiary; final byte[] png; final int w, h;
        private Cell(String text, String secondary, String tertiary, byte[] png, int w, int h) {
            this.text = text; this.secondary = secondary; this.tertiary = tertiary; this.png = png; this.w = w; this.h = h;
        }
        public static Cell text(String t) { return new Cell(t, null, null, null, 0, 0); }
        public static Cell details(String primary, String secondary) { return details(primary, secondary, null); }
        public static Cell details(String primary, String secondary, String tertiary) {
            return new Cell(primary, secondary, tertiary, null, 0, 0);
        }
        public static Cell image(byte[] png, int widthPx, int heightPx) { return new Cell(null, null, null, png, widthPx, heightPx); }
    }

    public DocxWriter table(java.util.List<java.util.List<Cell>> rows) {
        return table(rows, null, 0, 0);
    }

    /** Creates a fixed-layout table suitable for printed operational documents. Widths are in twips. */
    public DocxWriter professionalTable(java.util.List<java.util.List<Cell>> rows, int[] widths,
                                        int headerRows, int minimumRowHeight) {
        return table(rows, widths, headerRows, minimumRowHeight);
    }

    private DocxWriter table(java.util.List<java.util.List<Cell>> rows, int[] widths,
                             int headerRows, int minimumRowHeight) {
        body.append("<w:tbl><w:tblPr>");
        if (widths != null) {
            int total = 0; for (int width : widths) total += width;
            body.append("<w:tblW w:w=\"").append(total).append("\" w:type=\"dxa\"/>");
        }
        body.append("<w:tblBorders>")
            .append("<w:top w:val=\"single\" w:sz=\"8\" w:space=\"0\" w:color=\"94A3B8\"/>")
            .append("<w:left w:val=\"single\" w:sz=\"8\" w:space=\"0\" w:color=\"94A3B8\"/>")
            .append("<w:bottom w:val=\"single\" w:sz=\"8\" w:space=\"0\" w:color=\"94A3B8\"/>")
            .append("<w:right w:val=\"single\" w:sz=\"8\" w:space=\"0\" w:color=\"94A3B8\"/>")
            .append("<w:insideH w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"CBD5E1\"/>")
            .append("<w:insideV w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"CBD5E1\"/>")
            .append("</w:tblBorders>");
        if (widths != null) body.append("<w:tblLayout w:type=\"fixed\"/>");
        body.append("<w:tblCellMar><w:top w:w=\"90\" w:type=\"dxa\"/><w:left w:w=\"90\" w:type=\"dxa\"/>")
            .append("<w:bottom w:w=\"90\" w:type=\"dxa\"/><w:right w:w=\"90\" w:type=\"dxa\"/></w:tblCellMar>");
        body.append("</w:tblPr>");
        if (widths != null) {
            body.append("<w:tblGrid>");
            for (int width : widths) body.append("<w:gridCol w:w=\"").append(width).append("\"/>");
            body.append("</w:tblGrid>");
        }
        for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
            java.util.List<Cell> row = rows.get(rowIndex);
            boolean header = rowIndex < headerRows;
            body.append("<w:tr><w:trPr><w:cantSplit/>");
            if (header) body.append("<w:tblHeader/>");
            if (!header && minimumRowHeight > 0)
                body.append("<w:trHeight w:val=\"").append(minimumRowHeight).append("\" w:hRule=\"atLeast\"/>");
            body.append("</w:trPr>");
            for (int column = 0; column < row.size(); column++) {
                Cell cell = row.get(column);
                int width = widths != null && column < widths.length ? widths[column] : 0;
                body.append("<w:tc><w:tcPr><w:tcW w:w=\"").append(width)
                    .append("\" w:type=\"").append(widths == null ? "auto" : "dxa").append("\"/>");
                if (header) body.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"1F2937\"/>");
                else if (rowIndex % 2 == 0) body.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"F7F7F7\"/>");
                body.append("<w:vAlign w:val=\"center\"/></w:tcPr>");
                if (cell.png != null) body.append(imageParagraph(cell));
                else if (cell.secondary != null) body
                    .append("<w:p><w:pPr><w:spacing w:before=\"0\" w:after=\"25\" w:line=\"220\" w:lineRule=\"auto\"/></w:pPr>")
                    .append(styledRun(cell.text == null ? "" : cell.text, true, "111827", 18)).append("</w:p>")
                    .append("<w:p><w:pPr><w:spacing w:before=\"0\" w:after=\"0\" w:line=\"210\" w:lineRule=\"auto\"/></w:pPr>")
                    .append(styledRun(cell.secondary, false, "374151", 16)).append("</w:p>")
                    .append(cell.tertiary == null ? "" : "<w:p><w:pPr><w:spacing w:before=\"55\" w:after=\"0\" w:line=\"205\" w:lineRule=\"auto\"/>"
                        + "<w:shd w:val=\"clear\" w:fill=\"EEEEEE\"/></w:pPr>" + styledRun(cell.tertiary, false, "111827", 16) + "</w:p>");
                else body.append("<w:p><w:pPr><w:spacing w:before=\"0\" w:after=\"0\" w:line=\"220\" w:lineRule=\"auto\"/></w:pPr>")
                    .append(styledRun(cell.text == null ? "" : cell.text, header, header ? "FFFFFF" : "172033", header ? 18 : 17)).append("</w:p>");
                body.append("</w:tc>");
            }
            body.append("</w:tr>");
        }
        body.append("</w:tbl>");
        return this;
    }

    private String imageParagraph(Cell cell) {
        media.add(cell.png);
        int id = media.size();
        long cx = cell.w * 9525L, cy = cell.h * 9525L; // EMU per pixel at 96 DPI
        String rid = "rIdImg" + id;
        return "<w:p><w:pPr><w:spacing w:before=\"0\" w:after=\"0\"/><w:jc w:val=\"center\"/></w:pPr><w:r><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">"
            + "<wp:extent cx=\"" + cx + "\" cy=\"" + cy + "\"/>"
            + "<wp:docPr id=\"" + id + "\" name=\"img" + id + "\"/>"
            + "<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">"
            + "<pic:pic><pic:nvPicPr><pic:cNvPr id=\"" + id + "\" name=\"img" + id + "\"/><pic:cNvPicPr/></pic:nvPicPr>"
            + "<pic:blipFill><a:blip r:embed=\"" + rid + "\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>"
            + "<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"" + cx + "\" cy=\"" + cy + "\"/></a:xfrm>"
            + "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic>"
            + "</a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>";
    }

    public DocxWriter heading(String text) {
        body.append("<w:p><w:pPr><w:pStyle w:val=\"Heading1\"/></w:pPr>")
            .append(run(text)).append("</w:p>");
        return this;
    }

    public DocxWriter landscape() { landscape = true; return this; }

    public DocxWriter manifestHeader(String title, String manifestId, String scopeLabel, String scope,
                                     String date, String prepared, String preparedUtc, int packages, Cell qr) {
        int totalWidth = landscape ? 14300 : 10800;
        int qrWidth = landscape ? 2300 : 2000;
        int detailsWidth = totalWidth - qrWidth;
        body.append("<w:tbl><w:tblPr><w:tblW w:w=\"").append(totalWidth).append("\" w:type=\"dxa\"/>")
            .append("<w:tblBorders><w:top w:val=\"single\" w:sz=\"12\" w:color=\"374151\"/>")
            .append("<w:left w:val=\"single\" w:sz=\"12\" w:color=\"374151\"/><w:bottom w:val=\"single\" w:sz=\"12\" w:color=\"374151\"/>")
            .append("<w:right w:val=\"single\" w:sz=\"12\" w:color=\"374151\"/><w:insideV w:val=\"nil\"/></w:tblBorders>")
            .append("<w:tblLayout w:type=\"fixed\"/>")
            .append("<w:tblCellMar><w:top w:w=\"220\" w:type=\"dxa\"/><w:left w:w=\"240\" w:type=\"dxa\"/>")
            .append("<w:bottom w:w=\"220\" w:type=\"dxa\"/><w:right w:w=\"240\" w:type=\"dxa\"/></w:tblCellMar></w:tblPr>")
            .append("<w:tblGrid><w:gridCol w:w=\"").append(detailsWidth).append("\"/><w:gridCol w:w=\"").append(qrWidth)
            .append("\"/></w:tblGrid><w:tr><w:trPr><w:cantSplit/></w:trPr>")
            .append("<w:tc><w:tcPr><w:tcW w:w=\"").append(detailsWidth).append("\" w:type=\"dxa\"/><w:vAlign w:val=\"center\"/></w:tcPr>")
            .append("<w:p><w:pPr><w:spacing w:after=\"60\"/></w:pPr>").append(styledRun("COMMERCIAL TRACKING", true, "4B5563", 18)).append("</w:p>")
            .append("<w:p><w:pPr><w:spacing w:after=\"180\"/></w:pPr>").append(styledRun(title, true, "111827", 34)).append("</w:p>")
            .append(labelValue("Manifest ID", manifestId)).append(labelValue(scopeLabel, scope))
            .append(labelValue("Manifest date", date)).append(labelValue("Prepared", prepared + "  |  " + preparedUtc))
            .append(labelValue("Package count", String.valueOf(packages))).append("</w:tc>")
            .append("<w:tc><w:tcPr><w:tcW w:w=\"").append(qrWidth).append("\" w:type=\"dxa\"/><w:shd w:val=\"clear\" w:fill=\"F3F4F6\"/><w:vAlign w:val=\"center\"/></w:tcPr>")
            .append(imageParagraph(qr)).append("<w:p><w:pPr><w:spacing w:before=\"80\" w:after=\"0\"/><w:jc w:val=\"center\"/></w:pPr>")
            .append(styledRun("SCAN MANIFEST", true, "374151", 16)).append("</w:p></w:tc></w:tr></w:tbl>")
            .append("<w:p><w:pPr><w:spacing w:after=\"80\"/></w:pPr></w:p>");
        return this;
    }

    public DocxWriter sectionHeading(String text) {
        body.append("<w:p><w:pPr><w:keepNext/><w:pBdr><w:bottom w:val=\"single\" w:sz=\"8\" w:space=\"4\" w:color=\"28718F\"/></w:pBdr>")
            .append("<w:spacing w:before=\"240\" w:after=\"100\"/></w:pPr>")
            .append(styledRun(text, true, "111827", 24)).append("</w:p>");
        return this;
    }

    public DocxWriter notice(String text) {
        body.append("<w:p><w:pPr><w:shd w:val=\"clear\" w:fill=\"FFF4D6\"/><w:spacing w:before=\"80\" w:after=\"140\"/>")
            .append("<w:ind w:left=\"140\" w:right=\"140\"/></w:pPr>").append(styledRun(text, false, "713F12", 18)).append("</w:p>");
        return this;
    }

    public DocxWriter signatureBlock(String statement) {
        int totalWidth = landscape ? 14300 : 10800;
        int dateWidth = landscape ? 4800 : 3300;
        int signatureWidth = totalWidth - dateWidth;
        body.append("<w:p><w:pPr><w:keepLines/><w:spacing w:before=\"280\" w:after=\"180\"/></w:pPr>")
            .append(styledRun(statement, false, "334155", 19)).append("</w:p>")
            .append("<w:tbl><w:tblPr><w:tblW w:w=\"").append(totalWidth).append("\" w:type=\"dxa\"/><w:tblBorders><w:bottom w:val=\"nil\"/></w:tblBorders></w:tblPr>")
            .append("<w:tblGrid><w:gridCol w:w=\"").append(signatureWidth).append("\"/><w:gridCol w:w=\"").append(dateWidth)
            .append("\"/></w:tblGrid><w:tr><w:trPr><w:cantSplit/></w:trPr>")
            .append(signatureCell("Operator / recipient signature", signatureWidth)).append(signatureCell("Date", dateWidth)).append("</w:tr></w:tbl>");
        return this;
    }

    public DocxWriter paragraph(String text) {
        body.append("<w:p>").append(run(text)).append("</w:p>");
        return this;
    }

    static String run(String text) {
        return "<w:r><w:t xml:space=\"preserve\">" + xml(text) + "</w:t></w:r>";
    }

    private static String styledRun(String text, boolean bold, String color, int halfPoints) {
        return "<w:r><w:rPr>" + (bold ? "<w:b/>" : "") + "<w:color w:val=\"" + color
            + "\"/><w:sz w:val=\"" + halfPoints + "\"/><w:szCs w:val=\"" + halfPoints
            + "\"/></w:rPr><w:t xml:space=\"preserve\">" + xml(text) + "</w:t></w:r>";
    }

    private static String labelValue(String label, String value) {
        return "<w:p><w:pPr><w:spacing w:after=\"45\"/></w:pPr>" + styledRun(label + ":  ", true, "475569", 18)
            + styledRun(value, false, "172033", 19) + "</w:p>";
    }

    private static String signatureCell(String label, int width) {
        return "<w:tc><w:tcPr><w:tcW w:w=\"" + width + "\" w:type=\"dxa\"/><w:tcMar><w:right w:w=\"300\" w:type=\"dxa\"/></w:tcMar></w:tcPr>"
            + "<w:p><w:pPr><w:pBdr><w:bottom w:val=\"single\" w:sz=\"6\" w:space=\"4\" w:color=\"64748B\"/></w:pBdr><w:spacing w:before=\"360\" w:after=\"40\"/></w:pPr></w:p>"
            + "<w:p><w:pPr><w:spacing w:after=\"0\"/></w:pPr>" + styledRun(label, false, "64748B", 16) + "</w:p></w:tc>";
    }

    static String xml(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;");
    }

    public void save(Path out) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(out))) {
            write(zip, "[Content_Types].xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Default Extension=\"png\" ContentType=\"image/png\"/>"
                + "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
                + "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>"
                + "</Types>");
            write(zip, "_rels/.rels",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>"
                + "</Relationships>");
            write(zip, "word/_rels/document.xml.rels",
                "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + relationships() + "</Relationships>");
            write(zip, "word/document.xml", document());
            write(zip, "word/styles.xml", styles());
            writeMedia(zip);
        }
    }

    String relationships() {
        StringBuilder r = new StringBuilder();
        r.append("<Relationship Id=\"rIdStyles\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>");
        for (int i = 1; i <= media.size(); i++)
            r.append("<Relationship Id=\"rIdImg").append(i)
             .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/image")
             .append(i).append(".png\"/>");
        return r.toString();
    }

    void writeMedia(ZipOutputStream zip) throws IOException {
        for (int i = 0; i < media.size(); i++)
            writeBytes(zip, "word/media/image" + (i + 1) + ".png", media.get(i));
    }

    private String document() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
            + "<w:document "
            + "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" "
            + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" "
            + "xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" "
            + "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" "
            + "xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">"
            + "<w:body>" + body + sectionProperties() + "</w:body></w:document>";
    }

    private String sectionProperties() {
        if (landscape)
            return "<w:sectPr><w:pgSz w:w=\"15840\" w:h=\"12240\" w:orient=\"landscape\"/>"
                + "<w:pgMar w:top=\"540\" w:right=\"720\" w:bottom=\"540\" w:left=\"720\" w:header=\"300\" w:footer=\"300\"/>"
                + "<w:cols w:space=\"720\"/><w:docGrid w:linePitch=\"360\"/></w:sectPr>";
        return "<w:sectPr><w:pgSz w:w=\"12240\" w:h=\"15840\"/><w:pgMar w:top=\"720\" w:right=\"720\" w:bottom=\"720\" w:left=\"720\"/></w:sectPr>";
    }

    private static String styles() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
            + "<w:styles xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">"
            + "<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Aptos\" w:hAnsi=\"Aptos\"/>"
            + "<w:sz w:val=\"20\"/><w:szCs w:val=\"20\"/><w:color w:val=\"172033\"/></w:rPr></w:rPrDefault>"
            + "<w:pPrDefault><w:pPr><w:spacing w:after=\"120\"/></w:pPr></w:pPrDefault></w:docDefaults>"
            + "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style>"
            + "<w:style w:type=\"paragraph\" w:styleId=\"Heading1\"><w:name w:val=\"heading 1\"/><w:basedOn w:val=\"Normal\"/>"
            + "<w:pPr><w:keepNext/><w:spacing w:before=\"240\" w:after=\"120\"/></w:pPr><w:rPr><w:b/><w:color w:val=\"111827\"/><w:sz w:val=\"32\"/></w:rPr></w:style>"
            + "</w:styles>";
    }

    private static void write(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    static void writeBytes(ZipOutputStream zip, String name, byte[] content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content);
        zip.closeEntry();
    }
}
