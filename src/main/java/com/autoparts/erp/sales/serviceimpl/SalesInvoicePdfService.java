package com.autoparts.erp.sales.serviceimpl;

import com.autoparts.erp.sales.dto.SalesProductResponse;
import com.autoparts.erp.sales.dto.SalesResponse;
import com.autoparts.erp.sales.enums.SupplyType;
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
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
public class SalesInvoicePdfService {

    private static final PDType1Font FONT_REGULAR = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private static final PDType1Font FONT_BOLD = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);

    private static final float MARGIN = 34f;
    private static final float BOTTOM_MARGIN = 46f;

    public byte[] generateInvoicePdf(SalesResponse sale) {
        return generateInvoicePdf(sale, "STANDARD");
    }

    public byte[] generateInvoicePdf(SalesResponse sale, String format) {
        if ("THERMAL".equalsIgnoreCase(format) || "ESTIMATE".equalsIgnoreCase(format)) {
            return generateThermalPdf(sale);
        }
        PDRectangle pageSize = resolvePageSize(sale);
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PdfCursor cursor = new PdfCursor(document, pageSize);
            cursor.newPage();

            drawFirstPageHeader(cursor, sale);
            drawTableHeader(cursor, sale);

            List<SalesProductResponse> items = sale.products() != null ? sale.products() : List.of();
            for (int i = 0; i < items.size(); i++) {
                drawProductRow(cursor, sale, i + 1, items.get(i));
            }

            drawTotalsAndFooterSection(cursor, sale);
            cursor.closeCurrentStream();

            stampPageNumbers(document, sale, pageSize);
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to generate sales invoice PDF", e);
        }
    }

    private PDRectangle resolvePageSize(SalesResponse sale) {
        if (sale.invoiceSettings() != null && "A5".equalsIgnoreCase(sale.invoiceSettings().printPageSize())) {
            return PDRectangle.A5;
        }
        return PDRectangle.A4;
    }

    private void drawFirstPageHeader(PdfCursor c, SalesResponse sale) throws IOException {
        SalesResponse.SellerProfileSnapshot seller = sale.sellerProfile();
        SalesResponse.InvoiceValidationStatus val = sale.invoiceValidation();

        String displayName = seller != null && hasText(seller.businessName())
                ? seller.businessName()
                : "Seller business profile not configured";
        drawCenteredText(c, displayName, FONT_BOLD, 15, c.y, Color.BLACK);
        c.y -= 16f;

        if (seller != null && hasText(seller.legalName()) && !seller.legalName().equalsIgnoreCase(displayName)) {
            drawCenteredText(c, "Legal Name: " + seller.legalName(), FONT_REGULAR, 9, c.y, new Color(60, 72, 88));
            c.y -= 12f;
        }

        if (seller != null) {
            String addr = buildSellerAddress(seller);
            if (hasText(addr)) {
                for (String line : wrapText(addr, FONT_REGULAR, 8.5f, c.contentWidth)) {
                    drawCenteredText(c, line, FONT_REGULAR, 8.5f, c.y, new Color(60, 72, 88));
                    c.y -= 11f;
                }
            }
            List<String> regLine = new ArrayList<>();
            if (hasText(seller.gstin())) regLine.add("GSTIN: " + seller.gstin());
            if (hasText(seller.phone())) regLine.add("Ph: " + seller.phone());
            if (hasText(seller.email())) regLine.add("Email: " + seller.email());
            if (!regLine.isEmpty()) {
                drawCenteredText(c, String.join(" | ", regLine), FONT_REGULAR, 8.5f, c.y, new Color(40, 50, 62));
                c.y -= 12f;
            }
        }

        String title = val != null && hasText(val.documentTitle()) ? val.documentTitle() : "SALES INVOICE";
        drawCenteredText(c, title, FONT_BOLD, 11, c.y, new Color(29, 78, 216));
        c.y -= 13f;

        if (val != null && !val.sellerProfileComplete() && val.missingSellerFields() != null && !val.missingSellerFields().isEmpty()) {
            String warn = "Incomplete seller profile (" + String.join(", ", val.missingSellerFields()) + ") - not a valid GST tax invoice";
            drawCenteredText(c, warn, FONT_BOLD, 8, c.y, new Color(185, 28, 28));
            c.y -= 11f;
        }

        drawHorizontalLine(c, c.y);
        c.y -= 12f;

        // Meta 2-column section
        float leftX = MARGIN;
        float rightX = MARGIN + c.contentWidth * 0.52f;
        float startY = c.y;

        float leftY = startY;
        leftY = drawKeyVal(c, leftX, leftY, "Invoice No: ", sale.invoiceNumber());
        leftY = drawKeyVal(c, leftX, leftY, "Invoice Date: ", String.valueOf(sale.saleDate()));

        float rightY = startY;
        String custName = hasText(sale.customerName()) ? sale.customerName() : "Walk-in Customer";
        rightY = drawKeyVal(c, rightX, rightY, "Bill To: ", custName);
        if (hasText(sale.customerPhone())) rightY = drawKeyVal(c, rightX, rightY, "Phone: ", sale.customerPhone());
        if (hasText(sale.billingAddress())) {
            for (String line : wrapText("Billing Address: " + sale.billingAddress(), FONT_REGULAR, 8.5f, c.contentWidth * 0.46f)) {
                drawText(c, line, FONT_REGULAR, 8.5f, rightX, rightY, Color.BLACK);
                rightY -= 11f;
            }
        }
        if (hasText(sale.shippingAddress()) && !Objects.equals(sale.shippingAddress(), sale.billingAddress())) {
            for (String line : wrapText("Shipping Address: " + sale.shippingAddress(), FONT_REGULAR, 8.5f, c.contentWidth * 0.46f)) {
                drawText(c, line, FONT_REGULAR, 8.5f, rightX, rightY, Color.BLACK);
                rightY -= 11f;
            }
        }

        c.y = Math.min(leftY, rightY) - 4f;
        drawHorizontalLine(c, c.y);
        c.y -= 10f;
    }

    private void drawContinuationHeader(PdfCursor c, SalesResponse sale) throws IOException {
        SalesResponse.SellerProfileSnapshot seller = sale.sellerProfile();
        String name = seller != null && hasText(seller.businessName()) ? seller.businessName() : "Sales Invoice";
        drawText(c, name + " | Invoice: " + sale.invoiceNumber() + " | Date: " + sale.saleDate() + " (Continued)", FONT_BOLD, 8.5f, MARGIN, c.y, new Color(51, 65, 85));
        c.y -= 10f;
        drawHorizontalLine(c, c.y);
        c.y -= 10f;
    }

    private float[] columnWidths(PdfCursor c) {
        // Sl, Part No., Description, Qty, Rate, Amount
        float w = c.contentWidth;
        return new float[]{
            w * 0.06f, // #
            w * 0.18f, // Part No.
            w * 0.38f, // Description
            w * 0.11f, // Qty
            w * 0.13f, // Rate
            w * 0.14f  // Amount
        };
    }

    private void drawTableHeader(PdfCursor c, SalesResponse sale) throws IOException {
        float[] cols = columnWidths(c);
        float headerHeight = 18f;

        c.stream.setNonStrokingColor(new Color(241, 245, 249));
        c.stream.addRect(MARGIN, c.y - headerHeight + 4f, c.contentWidth, headerHeight);
        c.stream.fill();
        c.stream.setNonStrokingColor(Color.BLACK);

        String[] headers = new String[]{"#", "Part No.", "Item Description", "Qty", "Rate", "Amount"};

        float x = MARGIN;
        for (int i = 0; i < headers.length; i++) {
            boolean right = i >= 3;
            drawCellText(c, headers[i], FONT_BOLD, 8f, x, c.y - 9f, cols[i], right);
            x += cols[i];
        }
        c.y -= headerHeight;
        drawHorizontalLine(c, c.y + 4f);
    }

    private void drawProductRow(PdfCursor c, SalesResponse sale, int slNo, SalesProductResponse item) throws IOException {
        float[] cols = columnWidths(c);

        String partNo = hasText(item.partNo()) ? item.partNo() : (hasText(item.productCode()) ? item.productCode() : "-");
        String desc = safe(item.productName())
                + (hasText(item.productCode()) && !Objects.equals(item.productCode(), partNo) ? " [" + item.productCode() + "]" : "");
        List<String> partLines = wrapText(partNo, FONT_REGULAR, 8f, cols[1] - 6f);
        List<String> descLines = wrapText(desc, FONT_REGULAR, 8f, cols[2] - 6f);
        int maxLines = Math.max(partLines.size(), descLines.size());
        // A single unusually long description must not push text below the page footer.
        // Split it into continuation fragments while keeping all monetary values on the first fragment.
        int linesPerPage = Math.max(1, (int) ((c.pageSize.getHeight() - 2 * MARGIN - 70f) / 10f));
        int offset = 0;
        boolean firstFragment = true;
        while (offset < maxLines) {
            int availableLines = Math.max(1, (int) ((c.y - BOTTOM_MARGIN - 5f) / 10f));
            int fragmentLines = Math.min(maxLines - offset, Math.min(linesPerPage, availableLines));
            if (fragmentLines <= 0 || c.y - (fragmentLines * 10f + 5f) < BOTTOM_MARGIN) {
                c.newPage();
                drawContinuationHeader(c, sale);
                drawTableHeader(c, sale);
                continue;
            }

            float textY = c.y - 9f;
            float x = MARGIN;
            if (firstFragment) {
                drawCellText(c, String.valueOf(slNo), FONT_REGULAR, 8f, x, textY, cols[0], false);
            }
            x += cols[0];

            for (int line = offset; line < Math.min(partLines.size(), offset + fragmentLines); line++) {
                drawText(c, partLines.get(line), FONT_REGULAR, 8f, x + 3f, textY - ((line - offset) * 10f), Color.BLACK);
            }
            x += cols[1];

            for (int line = offset; line < Math.min(descLines.size(), offset + fragmentLines); line++) {
                drawText(c, descLines.get(line), FONT_REGULAR, 8f, x + 3f, textY - ((line - offset) * 10f), Color.BLACK);
            }
            if (firstFragment) {
                x += cols[2];
                String qtyStr = formatQty(item.quantity()) + (hasText(item.unit()) ? " " + item.unit() : "");
                drawCellText(c, qtyStr, FONT_REGULAR, 8f, x, textY, cols[3], true);
                x += cols[3];
                drawCellText(c, formatMoney(item.unitPrice()), FONT_REGULAR, 8f, x, textY, cols[4], true);
                x += cols[4];
                drawCellText(c, formatMoney(item.lineTotal()), FONT_BOLD, 8f, x, textY, cols[5], true);
            }

            c.y -= fragmentLines * 10f + 5f;
            c.stream.setStrokingColor(new Color(226, 232, 240));
            c.stream.moveTo(MARGIN, c.y + 3f);
            c.stream.lineTo(MARGIN + c.contentWidth, c.y + 3f);
            c.stream.stroke();
            c.stream.setStrokingColor(Color.BLACK);
            offset += fragmentLines;
            firstFragment = false;

            if (offset < maxLines) {
                c.newPage();
                drawContinuationHeader(c, sale);
                drawTableHeader(c, sale);
            }
        }
    }

    private void drawTotalsAndFooterSection(PdfCursor c, SalesResponse sale) throws IOException {
        List<String> noteLines = hasText(sale.notes())
                ? wrapText("Notes: " + sale.notes(), FONT_REGULAR, 8f, c.contentWidth - 228f)
                : List.of();
        String terms = "Goods once sold cannot be returned.";
        List<String> termsLines = wrapText(terms, FONT_REGULAR, 7.5f, c.contentWidth);
        float totalsHeight = 10f + 4 * 11.5f + 8f + 8 * 12f + 14f + 14f;
        float requiredHeight = totalsHeight;
        if (c.y - requiredHeight < BOTTOM_MARGIN) {
            c.newPage();
            drawContinuationHeader(c, sale);
        }

        c.y -= 10f;
        float boxWidth = 210f;
        float boxX = MARGIN + c.contentWidth - boxWidth;

        BigDecimal packingForwarding = sale.packingForwardingAmount() != null
            ? sale.packingForwardingAmount()
            : BigDecimal.ZERO;
        c.y = drawTotalRow(c, boxX, boxWidth, "Subtotal", formatMoney(sale.subtotal()), false);
        c.y = drawTotalRow(c, boxX, boxWidth, "Packing & Forwarding", formatMoney(packingForwarding), false);
        if (sale.roundOffAmount() != null && sale.roundOffAmount().compareTo(BigDecimal.ZERO) != 0) {
            c.y = drawTotalRow(c, boxX, boxWidth, "Round Off", formatMoney(sale.roundOffAmount()), false);
        }
        drawHorizontalLine(c, c.y + 6f);
        c.y = drawTotalRow(c, boxX, boxWidth, "Grand Total (INR)", formatMoney(sale.grandTotal()), true);
        if (sale.paidAmount() != null && sale.paidAmount().compareTo(BigDecimal.ZERO) > 0) {
            c.y = drawTotalRow(c, boxX, boxWidth, "Received Amount", formatMoney(sale.paidAmount()), false);
        }
        if ("SETTLED".equalsIgnoreCase(sale.paymentStatus() != null ? sale.paymentStatus().name() : "")) {
            c.y = drawTotalRow(c, boxX, boxWidth, "Payment Status", "SETTLED", true);
            c.y = drawTotalRow(c, boxX, boxWidth, "Note", "No further payment required", false);
        }

        c.y -= 8f;
        for (String line : noteLines) {
            if (c.y - 11f < BOTTOM_MARGIN) {
                c.newPage();
                drawContinuationHeader(c, sale);
            }
            drawText(c, line, FONT_REGULAR, 8f, MARGIN, c.y, new Color(71, 85, 105));
            c.y -= 10f;
        }
        List<String> amountWordsLines = wrapText("Amount in Words: " + amountInWordsInr(sale.grandTotal()), FONT_BOLD, 8.5f, c.contentWidth);
        for (String line : amountWordsLines) {
            if (c.y - 12f < BOTTOM_MARGIN) {
                c.newPage();
                drawContinuationHeader(c, sale);
            }
            drawText(c, line, FONT_BOLD, 8.5f, MARGIN, c.y, Color.BLACK);
            c.y -= 12f;
        }

        if (c.y - 34f < BOTTOM_MARGIN) {
            c.newPage();
            drawContinuationHeader(c, sale);
        }
        drawText(c, "Terms & Conditions:", FONT_BOLD, 8f, MARGIN, c.y, Color.BLACK);
        c.y -= 10f;
        for (String line : termsLines) {
            if (c.y - 10f < BOTTOM_MARGIN) {
                c.newPage();
                drawContinuationHeader(c, sale);
            }
            drawText(c, line, FONT_REGULAR, 7.5f, MARGIN, c.y, new Color(71, 85, 105));
            c.y -= 9.5f;
        }
    }

    private byte[] generateThermalPdf(SalesResponse sale) {
        float width = 226f; // ~80mm thermal paper
        float margin = 10f;
        float contentW = width - 2 * margin;
        List<SalesProductResponse> items = sale.products() != null ? sale.products() : List.of();
        float estimatedHeight = Math.max(380f, 240f + items.size() * 34f);
        PDRectangle pageSize = new PDRectangle(width, estimatedHeight);
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(pageSize);
            document.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                float y = estimatedHeight - 18f;
                String bizName = sale.sellerProfile() != null && hasText(sale.sellerProfile().businessName())
                    ? sale.sellerProfile().businessName() : "AUTOPARTS ERP";
                stream.beginText();
                stream.setFont(FONT_BOLD, 10f);
                stream.newLineAtOffset(margin, y);
                stream.showText(sanitize(bizName));
                stream.endText();
                y -= 13f;

                stream.beginText();
                stream.setFont(FONT_BOLD, 8.5f);
                stream.newLineAtOffset(margin, y);
                stream.showText("ESTIMATE / THERMAL BILL");
                stream.endText();
                y -= 12f;

                String billNo = hasText(sale.thermalBillNumber()) ? sale.thermalBillNumber() : sale.invoiceNumber();
                y = drawThermalLine(stream, margin, y, "Bill No: " + safe(billNo), false);
                y = drawThermalLine(stream, margin, y, "Date: " + sale.saleDate(), false);
                String custName = hasText(sale.customerName()) ? sale.customerName() : "Walk-in Customer";
                y = drawThermalLine(stream, margin, y, "Customer: " + custName, false);
                y -= 4f;
                y = drawThermalLine(stream, margin, y, "----------------------------------------", false);

                for (SalesProductResponse item : items) {
                    String part = hasText(item.partNo()) ? item.partNo() : safe(item.productCode());
                    for (String line : wrapText(part + " - " + safe(item.productName()), FONT_REGULAR, 7.5f, contentW)) {
                        y = drawThermalLine(stream, margin, y, line, false);
                    }
                    String qtyRate = String.format("%s x %s = %s",
                        formatQty(item.quantity()), formatMoney(item.unitPrice()), formatMoney(item.lineTotal()));
                    y = drawThermalLine(stream, margin, y, qtyRate, true);
                }

                y = drawThermalLine(stream, margin, y, "----------------------------------------", false);
                y = drawThermalLine(stream, margin, y, "Subtotal: " + formatMoney(sale.subtotal()), false);
                BigDecimal pf = sale.packingForwardingAmount() != null ? sale.packingForwardingAmount() : BigDecimal.ZERO;
                y = drawThermalLine(stream, margin, y, "Packing & Forwarding: " + formatMoney(pf), false);
                if (sale.roundOffAmount() != null && sale.roundOffAmount().compareTo(BigDecimal.ZERO) != 0) {
                    y = drawThermalLine(stream, margin, y, "Round Off: " + formatMoney(sale.roundOffAmount()), false);
                }
                y = drawThermalLine(stream, margin, y, "GRAND TOTAL: " + formatMoney(sale.grandTotal()), true);
                if (sale.paidAmount() != null && sale.paidAmount().compareTo(BigDecimal.ZERO) > 0) {
                    y = drawThermalLine(stream, margin, y, "Received: " + formatMoney(sale.paidAmount()), false);
                }
                if ("SETTLED".equalsIgnoreCase(sale.paymentStatus() != null ? sale.paymentStatus().name() : "")) {
                    y = drawThermalLine(stream, margin, y, "Status: SETTLED", true);
                    y = drawThermalLine(stream, margin, y, "No further payment required", false);
                }
                y -= 4f;
                for (String line : wrapText("In Words: " + amountInWordsInr(sale.grandTotal()), FONT_REGULAR, 7f, contentW)) {
                    y = drawThermalLine(stream, margin, y, line, false);
                }
            }
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to generate thermal bill PDF", e);
        }
    }

    private float drawThermalLine(PDPageContentStream stream, float x, float y, String text, boolean bold) throws IOException {
        stream.beginText();
        stream.setFont(bold ? FONT_BOLD : FONT_REGULAR, 7.5f);
        stream.newLineAtOffset(x, y);
        stream.showText(sanitize(text));
        stream.endText();
        return y - 10.5f;
    }

    private void stampPageNumbers(PDDocument document, SalesResponse sale, PDRectangle pageSize) throws IOException {
        int totalPages = document.getNumberOfPages();
        String footerText = sale.invoiceSettings() != null && hasText(sale.invoiceSettings().footerText())
                ? sale.invoiceSettings().footerText()
                : "";
        for (int i = 0; i < totalPages; i++) {
            PDPage page = document.getPage(i);
            try (PDPageContentStream cs = new PDPageContentStream(document, page, PDPageContentStream.AppendMode.APPEND, true, true)) {
                float y = 24f;
                if (hasText(footerText)) {
                    cs.beginText();
                    cs.setFont(FONT_REGULAR, 7.5f);
                    cs.setNonStrokingColor(new Color(100, 116, 139));
                    cs.newLineAtOffset(MARGIN, y);
                    cs.showText(sanitize(footerText));
                    cs.endText();
                }
                String pageLabel = "Page " + (i + 1) + " of " + totalPages;
                float labelW = FONT_REGULAR.getStringWidth(pageLabel) / 1000f * 8f;
                cs.beginText();
                cs.setFont(FONT_REGULAR, 8f);
                cs.setNonStrokingColor(new Color(71, 85, 105));
                cs.newLineAtOffset(pageSize.getWidth() - MARGIN - labelW, y);
                cs.showText(pageLabel);
                cs.endText();
            }
        }
    }

    private float drawTotalRow(PdfCursor c, float x, float width, String label, String val, boolean bold) throws IOException {
        PDType1Font font = bold ? FONT_BOLD : FONT_REGULAR;
        float size = bold ? 9.5f : 8.5f;
        drawText(c, label, font, size, x, c.y, Color.BLACK);
        float valW = font.getStringWidth(sanitize(val)) / 1000f * size;
        drawText(c, val, font, size, x + width - valW, c.y, Color.BLACK);
        return c.y - (bold ? 14f : 12f);
    }

    private float drawKeyVal(PdfCursor c, float x, float y, String key, String value) throws IOException {
        drawText(c, key, FONT_BOLD, 8.5f, x, y, Color.BLACK);
        float kw = FONT_BOLD.getStringWidth(sanitize(key)) / 1000f * 8.5f;
        drawText(c, safe(value), FONT_REGULAR, 8.5f, x + kw, y, Color.BLACK);
        return y - 11.5f;
    }

    private void drawHorizontalLine(PdfCursor c, float y) throws IOException {
        c.stream.setStrokingColor(new Color(148, 163, 184));
        c.stream.moveTo(MARGIN, y);
        c.stream.lineTo(MARGIN + c.contentWidth, y);
        c.stream.stroke();
        c.stream.setStrokingColor(Color.BLACK);
    }

    private void drawCenteredText(PdfCursor c, String text, PDType1Font font, float size, float y, Color color) throws IOException {
        String s = sanitize(text);
        float width = font.getStringWidth(s) / 1000f * size;
        float x = Math.max(MARGIN, (c.pageSize.getWidth() - width) / 2f);
        drawText(c, s, font, size, x, y, color);
    }

    private void drawCellText(PdfCursor c, String text, PDType1Font font, float size, float x, float y, float colW, boolean rightAlign) throws IOException {
        String s = sanitize(text);
        float textW = font.getStringWidth(s) / 1000f * size;
        float drawX = rightAlign ? Math.max(x + 2f, x + colW - textW - 3f) : x + 3f;
        drawText(c, s, font, size, drawX, y, Color.BLACK);
    }

    private void drawText(PdfCursor c, String text, PDType1Font font, float size, float x, float y, Color color) throws IOException {
        c.stream.beginText();
        c.stream.setFont(font, size);
        c.stream.setNonStrokingColor(color);
        c.stream.newLineAtOffset(x, y);
        c.stream.showText(sanitize(text));
        c.stream.endText();
    }

    private List<String> wrapText(String text, PDType1Font font, float fontSize, float maxWidth) throws IOException {
        String cleaned = sanitize(text);
        List<String> lines = new ArrayList<>();
        if (cleaned.isEmpty()) {
            lines.add("");
            return lines;
        }
        String[] words = cleaned.split("\\s+");
        StringBuilder current = new StringBuilder();
        for (String word : words) {
            // Split exceptionally long identifiers/URLs instead of allowing one word to overflow a column.
            if (font.getStringWidth(word) / 1000f * fontSize > maxWidth) {
                if (!current.isEmpty()) {
                    lines.add(current.toString());
                    current.setLength(0);
                }
                StringBuilder fragment = new StringBuilder();
                for (char ch : word.toCharArray()) {
                    String candidate = fragment.toString() + ch;
                    if (!fragment.isEmpty() && font.getStringWidth(candidate) / 1000f * fontSize > maxWidth) {
                        lines.add(fragment.toString());
                        fragment.setLength(0);
                    }
                    fragment.append(ch);
                }
                if (!fragment.isEmpty()) lines.add(fragment.toString());
                continue;
            }
            String candidate = current.isEmpty() ? word : current + " " + word;
            float w = font.getStringWidth(candidate) / 1000f * fontSize;
            if (w <= maxWidth) {
                current = new StringBuilder(candidate);
            } else {
                if (!current.isEmpty()) {
                    lines.add(current.toString());
                }
                current = new StringBuilder(word);
            }
        }
        if (!current.isEmpty()) lines.add(current.toString());
        return lines;
    }

    private String buildSellerAddress(SalesResponse.SellerProfileSnapshot s) {
        List<String> parts = new ArrayList<>();
        String street = hasText(s.registeredAddress()) ? s.registeredAddress() : s.shopAddress();
        if (hasText(street)) parts.add(street);
        if (hasText(s.city())) parts.add(s.city());
        if (hasText(s.state())) {
            parts.add(hasText(s.stateCode()) ? s.state() + " (" + s.stateCode() + ")" : s.state());
        }
        if (hasText(s.pincode())) parts.add(s.pincode());
        return String.join(", ", parts);
    }

    private String formatMoney(BigDecimal v) {
        BigDecimal amt = v != null ? v.setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        return "Rs. " + amt.toPlainString();
    }

    private String formatQty(BigDecimal v) {
        if (v == null) return "0";
        return v.stripTrailingZeros().toPlainString();
    }

    private String amountInWordsInr(BigDecimal amount) {
        if (amount == null) return "INR Zero Only";
        BigDecimal scaled = amount.setScale(2, RoundingMode.HALF_UP);
        long rupees = scaled.longValue();
        int paise = scaled.remainder(BigDecimal.ONE).movePointRight(2).abs().intValue();
        String words = "INR " + numberToIndianWords(rupees);
        if (paise > 0) {
            words += " and " + numberToIndianWords(paise) + " Paise";
        }
        return words + " Only";
    }

    private static String numberToIndianWords(long n) {
        if (n == 0) return "Zero";
        if (n < 0) return "Minus " + numberToIndianWords(-n);
        String[] units = {"", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten",
                "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen", "Seventeen", "Eighteen", "Nineteen"};
        String[] tens = {"", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"};

        StringBuilder sb = new StringBuilder();
        if (n >= 10_000_000) {
            sb.append(numberToIndianWords(n / 10_000_000)).append(" Crore ");
            n %= 10_000_000;
        }
        if (n >= 100_000) {
            sb.append(twoDigitsToWords((int) (n / 100_000), units, tens)).append(" Lakh ");
            n %= 100_000;
        }
        if (n >= 1_000) {
            sb.append(twoDigitsToWords((int) (n / 1_000), units, tens)).append(" Thousand ");
            n %= 1_000;
        }
        if (n >= 100) {
            sb.append(units[(int) (n / 100)]).append(" Hundred ");
            n %= 100;
        }
        if (n > 0) {
            if (!sb.isEmpty()) sb.append("and ");
            sb.append(twoDigitsToWords((int) n, units, tens));
        }
        return sb.toString().trim();
    }

    private static String twoDigitsToWords(int n, String[] units, String[] tens) {
        if (n < 20) return units[n];
        return tens[n / 10] + (n % 10 != 0 ? " " + units[n % 10] : "");
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private static String sanitize(String s) {
        if (s == null) return "";
        return s.replace("₹", "Rs. ")
                .replace("—", "-")
                .replace("–", "-")
                .replace("·", "|")
                .replaceAll("[\\r\\n\\t]+", " ")
                .replaceAll("[^\\x20-\\x7E]", "");
    }

    private static final class PdfCursor {
        final PDDocument document;
        final PDRectangle pageSize;
        final float contentWidth;
        PDPageContentStream stream;
        float y;

        PdfCursor(PDDocument document, PDRectangle pageSize) {
            this.document = document;
            this.pageSize = pageSize;
            this.contentWidth = pageSize.getWidth() - (2 * MARGIN);
        }

        void newPage() throws IOException {
            closeCurrentStream();
            PDPage page = new PDPage(pageSize);
            document.addPage(page);
            stream = new PDPageContentStream(document, page);
            y = pageSize.getHeight() - MARGIN;
        }

        void closeCurrentStream() throws IOException {
            if (stream != null) {
                stream.close();
                stream = null;
            }
        }
    }
}
