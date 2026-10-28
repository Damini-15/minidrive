package com.example.minidrive.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

/** Small PNG previews: the first page of a PDF, or a scaled-down image. */
@Service
public class ThumbnailService {

    private static final int WIDTH = 320;

    /** Returns PNG bytes, or null when this type has no preview (e.g. docx). */
    public byte[] render(byte[] data, String extension) {
        try {
            BufferedImage source = switch (extension) {
                case "pdf" -> firstPage(data);
                case "jpg", "jpeg", "png" -> ImageIO.read(new ByteArrayInputStream(data));
                default -> null;
            };
            if (source == null) {
                return null;
            }
            return toPng(scale(source));
        } catch (Exception e) {
            return null;
        }
    }

    private BufferedImage firstPage(byte[] data) throws Exception {
        try (PDDocument document = Loader.loadPDF(data)) {
            if (document.getNumberOfPages() == 0) {
                return null;
            }
            return new PDFRenderer(document).renderImageWithDPI(0, 72);
        }
    }

    private BufferedImage scale(BufferedImage source) {
        int width = Math.min(WIDTH, source.getWidth());
        int height = Math.max(1, source.getHeight() * width / source.getWidth());
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, width, height);
        g.drawImage(source, 0, 0, width, height, null);
        g.dispose();
        return out;
    }

    private byte[] toPng(BufferedImage image) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }
}
