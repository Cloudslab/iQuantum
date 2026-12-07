/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.report;

import org.apache.batik.transcoder.TranscoderInput;
import org.apache.batik.transcoder.TranscoderOutput;
import org.apache.fop.configuration.Configuration;
import org.apache.fop.configuration.DefaultConfigurationBuilder;
import org.apache.fop.svg.PDFTranscoder;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Calendar;
import java.util.List;

/**
 * Turns SVG pages into one vector PDF: Apache Batik (through FOP's PDF transcoder) renders each page with Inter and
 * DejaVu Sans embedded, and PDFBox joins the pages.
 */
public final class PdfRenderer {

    private static final String[] FONTS = {"Inter-Regular.otf", "Inter-SemiBold.otf", "DejaVuSans.ttf"};
    private static Path fontDir;

    private PdfRenderer() {
    }

    /**
     * @param pages   SVG documents, one per page
     * @param out     the PDF to write
     * @param title   document title
     * @param subject document subject
     * @throws IOException if writing fails
     */
    public static void write(List<String> pages, Path out, String title, String subject) throws IOException {
        Configuration cfg = fontConfiguration();
        PDFMergerUtility merger = new PDFMergerUtility();
        ByteArrayOutputStream joined = new ByteArrayOutputStream();
        merger.setDestinationStream(joined);
        for (String svg : pages) {
            PDFTranscoder t = new PDFTranscoder();
            try {
                t.configure(cfg);
            } catch (Exception e) {
                throw new IOException("cannot configure the PDF fonts", e);
            }
            t.addTranscodingHint(PDFTranscoder.KEY_PIXEL_UNIT_TO_MILLIMETER, 25.4f / 72f);
            ByteArrayOutputStream page = new ByteArrayOutputStream();
            try {
                t.transcode(new TranscoderInput(new StringReader(svg)), new TranscoderOutput(page));
            } catch (Exception e) {
                throw new IOException("cannot render a report page to PDF", e);
            }
            merger.addSource(new ByteArrayInputStream(page.toByteArray()));
        }
        merger.mergeDocuments(MemoryUsageSetting.setupMainMemoryOnly());
        try (PDDocument doc = PDDocument.load(joined.toByteArray())) {
            PDDocumentInformation info = doc.getDocumentInformation();
            info.setTitle(title);
            info.setSubject(subject);
            info.setCreator("iQuantum2 report engine");
            info.setProducer("iQuantum2 (Apache Batik, Apache PDFBox)");
            info.setCreationDate(Calendar.getInstance());
            Files.createDirectories(out.toAbsolutePath().getParent());
            doc.save(out.toFile());
        }
    }

    private static synchronized Configuration fontConfiguration() throws IOException {
        if (fontDir == null) {
            Path dir = Files.createTempDirectory("iquantum2-fonts");
            dir.toFile().deleteOnExit();
            for (String f : FONTS) {
                try (InputStream in = PdfRenderer.class.getResourceAsStream("/org/iquantum/report/fonts/" + f)) {
                    if (in == null) {
                        throw new IOException("missing font " + f);
                    }
                    Path p = dir.resolve(f);
                    Files.copy(in, p, StandardCopyOption.REPLACE_EXISTING);
                    p.toFile().deleteOnExit();
                }
            }
            fontDir = dir;
        }
        String base = fontDir.toUri().toString();
        String xml = "<cfg><fonts>"
                + "<font kerning='yes' embed-url='" + base + FONTS[0] + "'><font-triplet name='Inter' style='normal' weight='normal'/></font>"
                + "<font kerning='yes' embed-url='" + base + FONTS[1] + "'><font-triplet name='Inter' style='normal' weight='bold'/></font>"
                + "<font embed-url='" + base + FONTS[2] + "'><font-triplet name='DejaVu Sans' style='normal' weight='normal'/>"
                + "<font-triplet name='DejaVu Sans' style='normal' weight='bold'/><font-triplet name='sans-serif' style='normal' weight='normal'/></font>"
                + "</fonts></cfg>";
        try {
            return new DefaultConfigurationBuilder().build(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IOException("bad font configuration", e);
        }
    }
}
