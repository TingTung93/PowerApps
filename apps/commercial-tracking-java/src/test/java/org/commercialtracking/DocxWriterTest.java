package org.commercialtracking;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class DocxWriterTest {
    public static void main(String[] args) throws Exception {
        Path out = Files.createTempFile("commercial-docx-", ".docx");
        new DocxWriter()
                .heading("Inbound Receiving Manifest")
                .paragraph("Manifest ID: MNF-20260804-ABCDEF & <ok>")
                .save(out);
        try (ZipFile zip = new ZipFile(out.toFile())) {
            check(zip.getEntry("[Content_Types].xml") != null, "content types part");
            check(zip.getEntry("_rels/.rels") != null, "root rels part");
            check(zip.getEntry("word/document.xml") != null, "document part");
            ZipEntry doc = zip.getEntry("word/document.xml");
            String xml = new String(readAll(zip, doc), StandardCharsets.UTF_8);
            check(xml.contains("Inbound Receiving Manifest"), "heading text present");
            check(xml.contains("MNF-20260804-ABCDEF &amp; &lt;ok&gt;"), "paragraph text XML-escaped");
        }

        Path withImage = Files.createTempFile("commercial-docx-img-", ".docx");
        byte[] png = QrCode.encode("1Z999AA10123456784").toPng(4, 2);
        java.util.List<DocxWriter.Cell> row = new java.util.ArrayList<DocxWriter.Cell>();
        row.add(DocxWriter.Cell.text("1Z999AA10123456784"));
        row.add(DocxWriter.Cell.image(png, 96, 96));
        java.util.List<java.util.List<DocxWriter.Cell>> rows = new java.util.ArrayList<java.util.List<DocxWriter.Cell>>();
        rows.add(row);
        new DocxWriter().heading("Grid").table(rows).save(withImage);
        try (ZipFile zip = new ZipFile(withImage.toFile())) {
            check(zip.getEntry("word/media/image1.png") != null, "image media part");
            String rels = new String(readAll(zip, zip.getEntry("word/_rels/document.xml.rels")), StandardCharsets.UTF_8);
            check(rels.contains("media/image1.png"), "image relationship");
            String xml = new String(readAll(zip, zip.getEntry("word/document.xml")), StandardCharsets.UTF_8);
            check(xml.contains("<w:tbl>"), "table element");
            check(xml.contains("<w:drawing>"), "inline drawing");
            check(xml.contains("<w:jc w:val=\"center\"/>"), "table image is centered");
            check(zip.getEntry("word/styles.xml") != null, "styles part");
        }
        System.out.println("DocxWriterTest: PASS");
    }

    private static byte[] readAll(ZipFile zip, ZipEntry e) throws Exception {
        java.io.InputStream in = zip.getInputStream(e);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096]; int r;
        while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
        return out.toByteArray();
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
