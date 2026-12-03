package com.example.minidrive.service;

import com.example.minidrive.entity.FileText;
import com.example.minidrive.repository.FileTextRepository;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Reads the text inside PDF and Word files and searches it. */
@Service
public class FileTextService {

    private static final Logger log = LoggerFactory.getLogger(FileTextService.class);
    private static final int MAX_CHARS = 200_000;
    private static final int MAX_PDF_PAGES = 100;
    /** Upper limit on the unpacked size of a Word document, so a crafted file cannot exhaust memory. */
    private static final int MAX_XML_BYTES = 8 * 1024 * 1024;

    private final FileTextRepository repository;

    public FileTextService(FileTextRepository repository) {
        this.repository = repository;
    }

    /**
     * Saves the text of a PDF or Word file. Other types are ignored. A file that cannot be read is
     * saved with empty text so it is not retried, and never causes the upload to fail.
     */
    public void index(Long fileId, String fileName, byte[] data) {
        String ext = FileKind.extension(fileName);
        if (!ext.equals("pdf") && !ext.equals("docx")) {
            return;
        }
        String text = "";
        try {
            text = extract(ext, data);
        } catch (Exception e) {
            log.warn("Could not read text from file {}: {}", fileId, e.getMessage());
        }
        try {
            FileText row = new FileText();
            row.setFileId(fileId);
            row.setContent(text);
            repository.save(row);
        } catch (RuntimeException e) {
            log.warn("Could not save text for file {}: {}", fileId, e.getMessage());
        }
    }

    static String extract(String ext, byte[] data) throws IOException {
        String raw = ext.equals("pdf") ? pdfText(data) : docxText(data);
        String clean = raw.replaceAll("\\s+", " ").trim();
        return clean.length() > MAX_CHARS ? clean.substring(0, MAX_CHARS) : clean;
    }

    private static String pdfText(byte[] data) throws IOException {
        try (PDDocument document = Loader.loadPDF(data)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setEndPage(MAX_PDF_PAGES);
            return stripper.getText(document);
        }
    }

    /** A .docx is a zip file; the body text lives in word/document.xml. */
    private static String docxText(byte[] data) throws IOException {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.getName().equals("word/document.xml")) {
                    String xml = new String(zip.readNBytes(MAX_XML_BYTES), StandardCharsets.UTF_8);
                    return xml.replaceAll("</w:p>|<w:tab/>|<w:br/>", " ")
                            .replaceAll("<[^>]+>", "")
                            .replace("&lt;", "<").replace("&gt;", ">")
                            .replace("&quot;", "\"").replace("&apos;", "'")
                            .replace("&amp;", "&");
                }
            }
        }
        return "";
    }

    /** File id to snippet, for the files among ids whose text contains q. */
    public Map<Long, String> search(Collection<Long> ids, String q) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return repository.search(ids, q).stream()
                .collect(Collectors.toMap(FileTextRepository.Match::getFileId, FileTextRepository.Match::getSnippet));
    }

    public void remove(Long fileId) {
        repository.findById(fileId).ifPresent(repository::delete);
    }
}
