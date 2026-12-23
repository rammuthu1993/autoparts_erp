package com.autoparts.erp.inventory.service;

import com.autoparts.erp.inventory.dto.NewProductEnquiryDtos.ItemResponse;
import com.autoparts.erp.inventory.dto.NewProductEnquiryDtos.Response;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class NewProductEnquiryPdfService {

    private static final float MARGIN = 36f;
    private static final float PAGE_WIDTH = PDRectangle.A4.getWidth();
    private static final float PAGE_HEIGHT = PDRectangle.A4.getHeight();
    private static final float CONTENT_WIDTH = PAGE_WIDTH - 2 * MARGIN;

    private record ImageEntry(int index, ItemResponse item, byte[] bytes) {}

    public byte[] generatePdf(Response enquiry, Map<UUID, byte[]> imagesByItemUuid, Map<String, Object> profile) {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDType1Font fontBold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDType1Font fontRegular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);

            List<ItemResponse> items = enquiry.items() == null ? List.of() : enquiry.items();
            List<ImageEntry> imageEntries = new ArrayList<>();
            int idx = 0;
            int pageNo = 0;
            float lastY = PAGE_HEIGHT - MARGIN;

            while (idx < items.size() || pageNo == 0) {
                PDPage page = new PDPage(PDRectangle.A4);
                doc.addPage(page);

                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    float y = PAGE_HEIGHT - MARGIN;
                    if (pageNo == 0) {
                        y = drawHeader(cs, fontBold, fontRegular, enquiry, profile, y);
                    } else {
                        cs.setNonStrokingColor(new Color(30, 41, 59));
                        writeText(cs, fontBold, 11f, MARGIN, y, "New Product Sourcing & Customer Enquiry (Continued)");
                        y -= 18f;
                    }

                    y = drawTableHeader(cs, fontBold, y);
                    int rowOnPage = 0;
                    while (idx < items.size()) {
                        ItemResponse item = items.get(idx);
                        byte[] imgBytes = item.uuid() != null ? imagesByItemUuid.get(item.uuid()) : null;
                        if (imgBytes != null && imgBytes.length > 0) {
                            imageEntries.add(new ImageEntry(idx + 1, item, imgBytes));
                        }
                        List<String> nameLines = wrapText(fontRegular, 8.5f, str(item.productName(), ""), 200f);
                        List<String> notesLines = wrapText(fontRegular, 8f, str(item.notes(), "-"), 140f);
                        int lineCount = Math.max(nameLines.size(), notesLines.size());
                        float rowH = Math.max(22f, 10f + lineCount * 11f);
                        if (rowOnPage > 0 && y - rowH < 56f) {
                            break;
                        }
                        y = drawRow(cs, fontRegular, idx + 1, item.partNo(), nameLines, notesLines, imgBytes != null && imgBytes.length > 0, y, rowH, rowOnPage % 2 == 1);
                        idx++;
                        rowOnPage++;
                    }
                    lastY = y;
                }
                pageNo++;
            }

            // Render large, easily readable product reference images
            if (!imageEntries.isEmpty()) {
                drawLargeImagesSection(doc, fontBold, fontRegular, imageEntries, lastY);
            }

            int totalPages = doc.getNumberOfPages();
            for (int p = 0; p < totalPages; p++) {
                try (PDPageContentStream cs = new PDPageContentStream(
                        doc, doc.getPage(p), PDPageContentStream.AppendMode.APPEND, true, true)) {
                    cs.setNonStrokingColor(new Color(100, 116, 139));
                    writeText(cs, fontRegular, 8.5f, MARGIN, 22f, "Autoparts ERP — New Product Sourcing & Customer Enquiry");
                    writeRightText(cs, fontRegular, 8.5f, PAGE_WIDTH - MARGIN, 22f, "Page " + (p + 1) + " of " + totalPages);
                }
            }

            doc.save(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to generate New Product Enquiry PDF.", ex);
        }
    }

    private void drawLargeImagesSection(
            PDDocument doc,
            PDType1Font fontBold,
            PDType1Font fontRegular,
            List<ImageEntry> entries,
            float currentY
    ) throws IOException {
        PDPage currentPage = doc.getPage(doc.getNumberOfPages() - 1);
        float y = currentY - 22f;

        if (y < 290f) {
            currentPage = new PDPage(PDRectangle.A4);
            doc.addPage(currentPage);
            y = PAGE_HEIGHT - MARGIN;
        }

        try (PDPageContentStream cs = new PDPageContentStream(
                doc, currentPage, PDPageContentStream.AppendMode.APPEND, true, true)) {
            cs.setNonStrokingColor(new Color(30, 41, 59));
            writeText(cs, fontBold, 11f, MARGIN, y, "Product Reference Images");
        }
        y -= 14f;

        float maxImgW = CONTENT_WIDTH - 20f;
        float maxImgH = 260f;

        for (ImageEntry entry : entries) {
            PDImageXObject img;
            try {
                img = PDImageXObject.createFromByteArray(doc, entry.bytes(), "large-item-" + entry.index());
            } catch (Exception ignored) {
                continue;
            }

            float scale = Math.min(maxImgW / img.getWidth(), maxImgH / img.getHeight());
            scale = Math.min(scale, 2.0f);
            float drawW = img.getWidth() * scale;
            float drawH = img.getHeight() * scale;
            float blockH = drawH + 42f;

            if (y - blockH < 46f) {
                currentPage = new PDPage(PDRectangle.A4);
                doc.addPage(currentPage);
                y = PAGE_HEIGHT - MARGIN;
            }

            try (PDPageContentStream cs = new PDPageContentStream(
                    doc, currentPage, PDPageContentStream.AppendMode.APPEND, true, true)) {
                cs.setNonStrokingColor(new Color(248, 250, 252));
                cs.addRect(MARGIN, y - blockH, CONTENT_WIDTH, blockH);
                cs.fill();
                cs.setStrokingColor(new Color(226, 232, 240));
                cs.addRect(MARGIN, y - blockH, CONTENT_WIDTH, blockH);
                cs.stroke();

                String caption = "#" + entry.index() + " — " + str(entry.item().productName(), "Product");
                cs.setNonStrokingColor(new Color(30, 41, 59));
                writeText(cs, fontBold, 9.5f, MARGIN + 10f, y - 16f, truncate(caption, 90));

                if (entry.item().notes() != null && !entry.item().notes().isBlank()) {
                    cs.setNonStrokingColor(new Color(100, 116, 139));
                    writeText(cs, fontRegular, 8.5f, MARGIN + 10f, y - 28f, truncate("Notes: " + entry.item().notes(), 92));
                }

                float imgX = MARGIN + (CONTENT_WIDTH - drawW) / 2f;
                float imgY = y - blockH + 8f;
                cs.drawImage(img, imgX, imgY, drawW, drawH);
            }
            y -= (blockH + 14f);
        }
    }

    private float drawHeader(
            PDPageContentStream cs,
            PDType1Font fontBold,
            PDType1Font fontRegular,
            Response enquiry,
            Map<String, Object> profile,
            float y
    ) throws IOException {
        String companyName = str(profile.get("business_name"), "Autoparts ERP");
        String address = joinParts(
                str(profile.get("shop_address"), ""),
                str(profile.get("city"), ""),
                str(profile.get("state"), ""),
                str(profile.get("pincode"), "")
        );
        String contact = joinParts(
                str(profile.get("phone"), "").isEmpty() ? "" : "Ph: " + str(profile.get("phone"), ""),
                str(profile.get("email"), ""),
                str(profile.get("gstin"), "").isEmpty() ? "" : "GSTIN: " + str(profile.get("gstin"), "")
        );

        cs.setNonStrokingColor(new Color(37, 99, 235));
        cs.addRect(MARGIN, y - 4f, CONTENT_WIDTH, 4f);
        cs.fill();
        y -= 22f;

        cs.setNonStrokingColor(new Color(30, 41, 59));
        writeText(cs, fontBold, 15f, MARGIN, y, companyName);
        writeRightText(cs, fontBold, 11f, PAGE_WIDTH - MARGIN, y, "New Product Sourcing & Customer Enquiry");
        y -= 14f;

        cs.setNonStrokingColor(new Color(100, 116, 139));
        if (!address.isEmpty()) writeText(cs, fontRegular, 8.5f, MARGIN, y, truncate(address, 65));
        writeRightText(cs, fontRegular, 8.5f, PAGE_WIDTH - MARGIN, y, "Ref: " + str(enquiry.referenceNumber(), "NPE-PREVIEW"));
        y -= 12f;
        if (!contact.isEmpty()) writeText(cs, fontRegular, 8.5f, MARGIN, y, truncate(contact, 70));
        writeRightText(cs, fontRegular, 8.5f, PAGE_WIDTH - MARGIN, y, "Date: " + LocalDate.now());
        y -= 14f;

        cs.setNonStrokingColor(new Color(239, 246, 255));
        cs.addRect(MARGIN, y - 24f, CONTENT_WIDTH, 24f);
        cs.fill();
        cs.setNonStrokingColor(new Color(30, 64, 175));
        writeText(
                cs,
                fontRegular,
                8.5f,
                MARGIN + 10f,
                y - 15f,
                "Product sourcing specification prepared from customer enquiry for procurement and supplier quotation."
        );
        y -= 32f;

        cs.setNonStrokingColor(new Color(30, 41, 59));
        writeText(cs, fontBold, 9f, MARGIN, y, "Title: " + truncate(str(enquiry.title(), "New Product Enquiry"), 65));
        writeRightText(cs, fontRegular, 8.5f, PAGE_WIDTH - MARGIN, y, "Prepared By: " + str(enquiry.createdBy(), "Inventory User"));
        y -= 14f;
        if (enquiry.notes() != null && !enquiry.notes().isBlank()) {
            cs.setNonStrokingColor(new Color(71, 85, 105));
            writeText(cs, fontRegular, 8.5f, MARGIN, y, "Notes: " + truncate(enquiry.notes(), 95));
            y -= 14f;
        }
        return y - 6f;
    }

    private float drawTableHeader(PDPageContentStream cs, PDType1Font fontBold, float y) throws IOException {
        float h = 22f;
        cs.setNonStrokingColor(new Color(30, 41, 59));
        cs.addRect(MARGIN, y - h, CONTENT_WIDTH, h);
        cs.fill();

        cs.setNonStrokingColor(Color.WHITE);
        float ty = y - 15f;
        writeText(cs, fontBold, 8.5f, MARGIN + 6f, ty, "#");
        writeText(cs, fontBold, 8.5f, MARGIN + 26f, ty, "Part No.");
        writeText(cs, fontBold, 8.5f, MARGIN + 114f, ty, "Product Name");
        writeText(cs, fontBold, 8.5f, MARGIN + 320f, ty, "Notes");
        writeText(cs, fontBold, 8.5f, MARGIN + 470f, ty, "Image");
        return y - h;
    }

    private float drawRow(
            PDPageContentStream cs,
            PDType1Font fontRegular,
            int index,
            String partNo,
            List<String> nameLines,
            List<String> notesLines,
            boolean hasImage,
            float y,
            float h,
            boolean shaded
    ) throws IOException {
        if (shaded) {
            cs.setNonStrokingColor(new Color(248, 250, 252));
            cs.addRect(MARGIN, y - h, CONTENT_WIDTH, h);
            cs.fill();
        }
        cs.setStrokingColor(new Color(226, 232, 240));
        cs.moveTo(MARGIN, y - h);
        cs.lineTo(MARGIN + CONTENT_WIDTH, y - h);
        cs.stroke();

        cs.setNonStrokingColor(new Color(30, 41, 59));
        float ty = y - 15f;
        writeText(cs, fontRegular, 8.5f, MARGIN + 6f, ty, String.valueOf(index));
        writeText(cs, fontRegular, 8f, MARGIN + 26f, ty, truncate(str(partNo, "-"), 15));
        for (int i = 0; i < nameLines.size(); i++) {
            writeText(cs, fontRegular, 8.5f, MARGIN + 114f, ty - (i * 11f), nameLines.get(i));
        }
        for (int i = 0; i < notesLines.size(); i++) {
            writeText(cs, fontRegular, 8f, MARGIN + 320f, ty - (i * 11f), notesLines.get(i));
        }
        writeText(cs, fontRegular, 8f, MARGIN + 470f, ty, hasImage ? "See below" : "-");
        return y - h;
    }

    private static List<String> wrapText(PDType1Font font, float size, String text, float maxWidth) throws IOException {
        String safe = sanitize(text).trim();
        if (safe.isEmpty()) {
            return List.of("");
        }
        List<String> lines = new ArrayList<>();
        String[] words = safe.split("\\s+");
        StringBuilder current = new StringBuilder();
        for (String word : words) {
            String candidate = current.isEmpty() ? word : current + " " + word;
            if (font.getStringWidth(candidate) / 1000f * size <= maxWidth) {
                current.setLength(0);
                current.append(candidate);
            } else {
                if (!current.isEmpty()) {
                    lines.add(current.toString());
                    current.setLength(0);
                }
                if (font.getStringWidth(word) / 1000f * size <= maxWidth) {
                    current.append(word);
                } else {
                    StringBuilder chunk = new StringBuilder();
                    for (int i = 0; i < word.length(); i++) {
                        char ch = word.charAt(i);
                        if (font.getStringWidth(chunk.toString() + ch) / 1000f * size > maxWidth && !chunk.isEmpty()) {
                            lines.add(chunk.toString());
                            chunk.setLength(0);
                        }
                        chunk.append(ch);
                    }
                    current.append(chunk);
                }
            }
        }
        if (!current.isEmpty()) {
            lines.add(current.toString());
        }
        return lines;
    }

    private static void writeText(PDPageContentStream cs, PDType1Font font, float size, float x, float y, String text) throws IOException {
        cs.beginText();
        cs.setFont(font, size);
        cs.newLineAtOffset(x, y);
        cs.showText(sanitize(text));
        cs.endText();
    }

    private static void writeRightText(PDPageContentStream cs, PDType1Font font, float size, float rightX, float y, String text) throws IOException {
        String safe = sanitize(text);
        float w = font.getStringWidth(safe) / 1000f * size;
        writeText(cs, font, size, rightX - w, y, safe);
    }

    private static String sanitize(String input) {
        if (input == null) return "";
        return input.replace('\n', ' ').replace('\r', ' ').replaceAll("[^\\x20-\\x7E]", " ");
    }

    private static String str(Object v, String fallback) {
        if (v == null) return fallback;
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? fallback : s;
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, Math.max(0, max - 3)) + "...";
    }

    private static String joinParts(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p != null && !p.isBlank()) {
                if (!sb.isEmpty()) sb.append(" / ");
                sb.append(p.trim());
            }
        }
        return sb.toString();
    }
}
