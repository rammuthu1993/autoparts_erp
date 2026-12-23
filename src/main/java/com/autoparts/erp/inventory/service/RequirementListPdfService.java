package com.autoparts.erp.inventory.service;

import com.autoparts.erp.inventory.dto.RequirementListDtos.ItemResponse;
import com.autoparts.erp.inventory.dto.RequirementListDtos.ListResponse;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class RequirementListPdfService {

    private static final float MARGIN = 36f;
    private static final float PAGE_WIDTH = PDRectangle.A4.getWidth();
    private static final float PAGE_HEIGHT = PDRectangle.A4.getHeight();
    private static final float CONTENT_WIDTH = PAGE_WIDTH - 2 * MARGIN;

    public byte[] generatePdf(ListResponse list, Map<String, Object> profile) {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDType1Font fontBold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDType1Font fontRegular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);

            List<ItemResponse> items = list.items() == null ? List.of() : list.items();
            int offset = 0;
            int pageIdx = 0;
            float minBottomY = 72f;

            while (offset < items.size() || pageIdx == 0) {
                PDPage page = new PDPage(PDRectangle.A4);
                doc.addPage(page);

                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    float y = PAGE_HEIGHT - MARGIN;
                    if (pageIdx == 0) {
                        y = drawHeader(cs, fontBold, fontRegular, list, profile, y);
                    } else {
                        cs.setNonStrokingColor(new Color(30, 41, 59));
                        writeText(cs, fontBold, 11f, MARGIN, y, "Product Purchase Order (Continued) — " + str(list.referenceNumber(), ""));
                        y -= 18f;
                    }
                    y = drawTableHeader(cs, fontBold, y);
                    int rowOnPage = 0;
                    while (offset < items.size()) {
                        ItemResponse item = items.get(offset);
                        List<String> nameLines = wrapText(fontRegular, 8.5f, str(item.displayName(), ""), 265f);
                        float rowH = Math.max(20f, 10f + nameLines.size() * 11f);
                        if (rowOnPage > 0 && y - rowH < minBottomY) {
                            break;
                        }
                        y = drawRow(cs, fontRegular, offset + 1, item, nameLines, rowH, y, rowOnPage % 2 == 1);
                        offset++;
                        rowOnPage++;
                    }
                    if (offset >= items.size() && y > 72f) {
                        cs.setNonStrokingColor(new Color(30, 41, 59));
                        writeText(cs, fontBold, 9f, MARGIN, y - 16f, "Total Products: " + items.size());
                        if (list.notes() != null && !list.notes().isBlank()) {
                            cs.setNonStrokingColor(new Color(71, 85, 105));
                            writeText(cs, fontRegular, 8.5f, MARGIN, y - 30f, "Notes: " + truncate(list.notes(), 95));
                        }
                    }
                }
                pageIdx++;
            }

            int totalPages = doc.getNumberOfPages();
            for (int p = 0; p < totalPages; p++) {
                try (PDPageContentStream cs = new PDPageContentStream(
                        doc, doc.getPage(p), PDPageContentStream.AppendMode.APPEND, true, true)) {
                    cs.setNonStrokingColor(new Color(100, 116, 139));
                    writeText(cs, fontRegular, 8.5f, MARGIN, 22f, "Autoparts ERP — Product Purchase Order");
                    String pageLabel = "Page " + (p + 1) + " of " + totalPages;
                    float w = fontRegular.getStringWidth(pageLabel) / 1000f * 8.5f;
                    writeText(cs, fontRegular, 8.5f, PAGE_WIDTH - MARGIN - w, 22f, pageLabel);
                }
            }
            doc.save(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to generate purchase order PDF.", ex);
        }
    }

    private float drawHeader(
            PDPageContentStream cs,
            PDType1Font fontBold,
            PDType1Font fontRegular,
            ListResponse list,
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
        writeRightText(cs, fontBold, 11.5f, PAGE_WIDTH - MARGIN, y, "Product Purchase Order");
        y -= 14f;

        cs.setNonStrokingColor(new Color(100, 116, 139));
        if (!address.isEmpty()) writeText(cs, fontRegular, 8.5f, MARGIN, y, truncate(address, 65));
        writeRightText(cs, fontRegular, 8.5f, PAGE_WIDTH - MARGIN, y, "Ref: " + str(list.referenceNumber(), "-"));
        y -= 12f;
        if (!contact.isEmpty()) writeText(cs, fontRegular, 8.5f, MARGIN, y, truncate(contact, 70));
        writeRightText(cs, fontRegular, 8.5f, PAGE_WIDTH - MARGIN, y, "Date: " + LocalDate.now());
        y -= 14f;

        float boxH = 42f;
        cs.setNonStrokingColor(new Color(248, 250, 252));
        cs.addRect(MARGIN, y - boxH, CONTENT_WIDTH, boxH);
        cs.fill();
        cs.setStrokingColor(new Color(226, 232, 240));
        cs.addRect(MARGIN, y - boxH, CONTENT_WIDTH, boxH);
        cs.stroke();

        cs.setNonStrokingColor(new Color(30, 41, 59));
        writeText(cs, fontBold, 9f, MARGIN + 10f, y - 16f, "List Title: " + truncate(str(list.title(), "Purchase Order"), 68));
        cs.setNonStrokingColor(new Color(71, 85, 105));
        writeText(cs, fontRegular, 8.5f, MARGIN + 10f, y - 31f, "Prepared By: " + str(list.createdBy(), "Inventory User"));

        return y - boxH - 12f;
    }

    private float drawTableHeader(PDPageContentStream cs, PDType1Font fontBold, float y) throws IOException {
        float h = 22f;
        cs.setNonStrokingColor(new Color(30, 41, 59));
        cs.addRect(MARGIN, y - h, CONTENT_WIDTH, h);
        cs.fill();

        cs.setNonStrokingColor(Color.WHITE);
        float ty = y - 15f;
        writeText(cs, fontBold, 8.5f, MARGIN + 4f, ty, "#");
        writeText(cs, fontBold, 8.5f, MARGIN + 24f, ty, "Part No.");
        writeText(cs, fontBold, 8.5f, MARGIN + 114f, ty, "Product Name");
        writeRightText(cs, fontBold, 8.5f, MARGIN + 420f, ty, "Qty");
        writeText(cs, fontBold, 8.5f, MARGIN + 432f, ty, "Remarks");
        return y - h;
    }

    private float drawRow(
            PDPageContentStream cs,
            PDType1Font fontRegular,
            int index,
            ItemResponse item,
            List<String> nameLines,
            float h,
            float y,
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
        float ty = y - 14f;
        writeText(cs, fontRegular, 8.5f, MARGIN + 4f, ty, String.valueOf(index));
        writeText(cs, fontRegular, 8.5f, MARGIN + 24f, ty, truncate(str(item.partNo(), "-"), 16));
        for (int i = 0; i < nameLines.size(); i++) {
            writeText(cs, fontRegular, 8.5f, MARGIN + 114f, ty - (i * 11f), nameLines.get(i));
        }
        writeRightText(cs, fontRegular, 8.5f, MARGIN + 420f, ty, item.requiredQty() != null ? item.requiredQty().stripTrailingZeros().toPlainString() : "1");
        writeText(cs, fontRegular, 8.5f, MARGIN + 432f, ty, truncate(str(item.remarks(), "-"), 18));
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
