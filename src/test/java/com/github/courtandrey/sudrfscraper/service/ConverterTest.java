package com.github.courtandrey.sudrfscraper.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.zip.GZIPInputStream;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Moscow City Court publishes decisions as files, and four libraries read them. This keeps
 * an update of those libraries from silently losing the texts: Converter turns any failure
 * into a null and a log line. All documents are invented.
 */
class ConverterTest {
    private static final String FIRST = "Именем Российской Федерации";
    private static final String SECOND = "Суд решил: исковые требования удовлетворить частично.";

    /** FIRST and SECOND saved as a Word 97 file; POI cannot create one from nothing. */
    private static final String DOC_GZIP_BASE64 = """
            H4sIAAAAAAACA+2cS0wUSxSG/+kpRkAeDSqOeK+2j6iJxoyvZFQkg3oBHxEEE7e+xQTEID7YsTFxqXHhxsRodGViNNe4lXsXd3eV
            jQtd4dJEI7pjIe1/qmtkANHB+ELO1zld1aeec6r6UZ0+0/+kYuDG/eoXGEMt4hgOi5DI0cUoi7IHPrDE6YbDMBRVQAmVKcWr2/+4
            AR2sfBSNcgUHNSYDf4tShiMEE1AlGdB6PpIWfJ4wLP9iPEu73d90RzfxZSTPbOTPQ0oJ5V8XZnkjMxo/j9c8pQJv5Pg5ZQ6UX53H
            Y+aRovz6JE2N2WC2UGpMgMDUmjpuabOR+0082kjtUqaup2RMytQzLW1Kschsoy5AhvpGajabTbz/p12ptWYX9QG2GklfYzUptpI2
            TdRKSdFsZtpWhrXMlWZsN9MamK+O8bRpYP5asxqlOkjfE3efH1JLTBNKmnbGsZeybWdy5DnvpRrmN4HP5KX/LUNJyjtgLiX6CgeL
            g9Lm8t6Ke7MG5vjJTPWozB/HX5mWxNQE05tKlKOY0+AEQw9xu60HMm9DT0JeHvagE13owEG7JvfsKltuHXIbaXa3ko7GIjO+7hrU
            Zd6FNxjKVWk7juIYaznDerr5rNjMeBfluN2fQht19WzrJFPH0uLeE8h7Jrt3Vy2T8wRTkBOXC5rnjyocvcmSAg2JS3lN+300Sgc7
            fZod28PwHMMWdlBMcZLpG1iPl0c9rehhmUMsKQZcl2frdTTLCWf0fHvcyF624yz33Sx7mKUD7GbsOI3bbV/QGaQKLyYx2M+Ot9k6
            n+9qXyYy/moQs8cGcT82TpvVBHEM+noWfSW3E30zHuABelGZ+va1y9xcPHJacpwK1eSKoiiKoiiKMp0Z5oraFI9fXYpm4ML1d0NN
            bf6dy4VYufzvZ7JGSbo0Ed8tMl6+VzsqiqIoiqIoiqIoylRd/3tP/396bfV8/8pVrv9XDd3V9b+iKIqiKIqiKIqiTE1ibg0fR/Rx
            vHxFL1/Kz0D0vw5FDIspMxF5N4s3Zhml3KVXQHwIgFmIvO/FU72KMtelz2MoLkfzKX9Q/qQsoCx06SKLc+LD+pcMPxRxaOi0/hh/
            Wc+LLvRMav5UoSCWrUvmUKIoconoi5LrP1VmKaXXxddgHw7iENpx9Kvmbxlnb+7vyaeM/QzeeS3st94tR7Cd4WGcsQ4fn/JAmYhq
            eDE5hybTPnLaL0CrbbXDesP0YAdbP/bR40bcODqts8lErGD7njt3823fH9X+2F8+uf6k2f5k7Z/MaV9RFEX5OXwA/sFcZABMAAA=
            """;

    @TempDir
    Path dir;

    @Test
    void readsDoc() throws IOException {
        byte[] packed = Base64.getMimeDecoder().decode(DOC_GZIP_BASE64);
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(packed))) {
            assertRead("decision.doc", in.readAllBytes());
        }
    }

    @Test
    void readsDocx() throws IOException {
        assertRead("decision.docx", docx());
    }

    @Test
    void readsPdf() throws IOException {
        assertRead("decision.pdf", pdf());
    }

    @Test
    void readsRtf() throws IOException {
        StringBuilder rtf = new StringBuilder("{\\rtf1\\ansi\\ansicpg1251\\deff0{\\fonttbl{\\f0\\fcharset204 Times New Roman;}}\\f0 ");
        for (byte b : (FIRST + "\n" + SECOND).getBytes("windows-1251")) {
            if (b == '\n') rtf.append("\\par ");
            else if (b < 0) rtf.append(String.format("\\'%02x", b & 0xff));
            else rtf.append((char) b);
        }
        assertRead("decision.rtf", rtf.append("}").toString().getBytes("US-ASCII"));
    }

    /** An unknown extension goes to Tika, which has to recognise the format from the content. */
    @Test
    void readsFilesOfUnknownExtension() throws IOException {
        assertRead("word.bin", docx());
        assertRead("page.bin", pdf());
        assertRead("site.html", ("<html><head><meta charset='windows-1251'></head><body><p>" + FIRST + "</p><p>"
                + SECOND + "</p></body></html>").getBytes("windows-1251"));
        assertRead("plain.txt", (FIRST + "\n" + SECOND).getBytes("UTF-8"));
    }

    private void assertRead(String name, byte[] content) throws IOException {
        Path file = Files.write(dir.resolve(name), content);
        String text = new Converter().getTxtFromFile(file.toFile());
        assertNotNull(text, name);
        String flat = text.replaceAll("\\s+", " ");
        assertTrue(flat.contains(FIRST) && flat.contains(SECOND), name + ": " + flat);
    }

    private static byte[] docx() throws IOException {
        try (XWPFDocument document = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            document.createParagraph().createRun().setText(FIRST);
            document.createParagraph().createRun().setText(SECOND);
            document.write(out);
            return out.toByteArray();
        }
    }

    private static byte[] pdf() throws IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream();
             InputStream font = PDDocument.class.getResourceAsStream("/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf")) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(PDType0Font.load(document, font), 11);
                content.newLineAtOffset(50, 700);
                content.showText(FIRST);
                content.newLineAtOffset(0, -20);
                content.showText(SECOND);
                content.endText();
            }
            document.save(out);
            return out.toByteArray();
        }
    }
}
