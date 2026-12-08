package com.weekend.app.invoice;

import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.weekend.app.config.AppProperties;
import com.weekend.app.config.Integrations;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;

/** Small helpers for our A4 documents: a letterhead, key-value blocks and simple tables. */
@Component
public class Pdfs {

    static final Font TITLE = new Font(Font.HELVETICA, 16, Font.BOLD);
    static final Font H2 = new Font(Font.HELVETICA, 11, Font.BOLD);
    static final Font BODY = new Font(Font.HELVETICA, 9.5f);
    static final Font BOLD = new Font(Font.HELVETICA, 9.5f, Font.BOLD);
    static final Font SMALL = new Font(Font.HELVETICA, 8, Font.NORMAL, new Color(110, 110, 110));
    static final Color RULE = new Color(225, 225, 225);
    static final Color BRAND = new Color(11, 122, 92);

    private final AppProperties props;
    private final Integrations integrations;

    public Pdfs(AppProperties props, Integrations integrations) {
        this.props = props;
        this.integrations = integrations;
    }

    public static String inr(long amount) {
        return "Rs. " + NumberFormat.getIntegerInstance(Locale.of("en", "IN")).format(amount);
    }

    /** Builds one document: letterhead first, then whatever body adds. */
    public byte[] build(String title, Consumer<Document> body) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 42, 42, 40, 48);
        PdfWriter.getInstance(doc, out);
        doc.addTitle(title);
        doc.addCreator(props.brandName());
        doc.open();
        letterhead(doc, title);
        body.accept(doc);
        doc.close();
        return out.toByteArray();
    }

    private void letterhead(Document doc, String title) {
        var site = integrations.site();
        PdfPTable t = new PdfPTable(new float[] {3, 2});
        t.setWidthPercentage(100);
        PdfPCell left = cell(null);
        left.addElement(new Paragraph(props.brandName(), new Font(Font.HELVETICA, 18, Font.BOLD, BRAND)));
        if (!blank(site.companyName())) {
            left.addElement(new Paragraph(site.companyName(), BOLD));
        }
        if (!blank(site.companyAddress())) {
            left.addElement(new Paragraph(site.companyAddress(), SMALL));
        }
        StringBuilder contact = new StringBuilder();
        if (!blank(site.gstin())) {
            contact.append("GSTIN ").append(site.gstin()).append("   ");
        }
        if (!blank(site.supportEmail())) {
            contact.append(site.supportEmail()).append("   ");
        }
        if (!blank(site.supportPhone())) {
            contact.append(site.supportPhone());
        }
        if (!contact.isEmpty()) {
            left.addElement(new Paragraph(contact.toString().trim(), SMALL));
        }
        t.addCell(left);
        PdfPCell right = cell(null);
        Paragraph tp = new Paragraph(title, TITLE);
        tp.setAlignment(Element.ALIGN_RIGHT);
        right.addElement(tp);
        t.addCell(right);
        add(doc, t);
        rule(doc);
    }

    public void heading(Document doc, String text) {
        Paragraph p = new Paragraph(text, H2);
        p.setSpacingBefore(12);
        p.setSpacingAfter(4);
        add(doc, p);
    }

    public void text(Document doc, String text, Font font) {
        Paragraph p = new Paragraph(text, font);
        p.setSpacingAfter(3);
        add(doc, p);
    }

    /** Two columns of label: value pairs. */
    public void facts(Document doc, List<String[]> rows) {
        PdfPTable t = new PdfPTable(new float[] {1.3f, 3});
        t.setWidthPercentage(100);
        for (String[] r : rows) {
            t.addCell(cell(new Phrase(r[0], SMALL)));
            t.addCell(cell(new Phrase(r[1] == null ? "-" : r[1], BODY)));
        }
        add(doc, t);
    }

    /** A table with a header row; columns after the first are right-aligned (amounts). */
    public void table(Document doc, float[] widths, String[] header, List<String[]> rows, String[] footer) {
        PdfPTable t = new PdfPTable(widths);
        t.setWidthPercentage(100);
        t.setSpacingBefore(4);
        t.setHeaderRows(1);
        for (int i = 0; i < header.length; i++) {
            PdfPCell c = cell(new Phrase(header[i], BOLD));
            c.setBorder(PdfPCell.BOTTOM);
            c.setBorderColor(RULE);
            c.setHorizontalAlignment(i == 0 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT);
            t.addCell(c);
        }
        for (String[] r : rows) {
            for (int i = 0; i < r.length; i++) {
                PdfPCell c = cell(new Phrase(r[i] == null ? "" : r[i], BODY));
                c.setHorizontalAlignment(i == 0 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT);
                c.setBorder(PdfPCell.BOTTOM);
                c.setBorderColor(RULE);
                t.addCell(c);
            }
        }
        if (footer != null) {
            for (int i = 0; i < footer.length; i++) {
                PdfPCell c = cell(new Phrase(footer[i] == null ? "" : footer[i], BOLD));
                c.setHorizontalAlignment(i == 0 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT);
                t.addCell(c);
            }
        }
        add(doc, t);
    }

    public void rule(Document doc) {
        Paragraph p = new Paragraph(new Chunk(new com.lowagie.text.pdf.draw.LineSeparator(0.6f, 100, RULE,
                Element.ALIGN_CENTER, -2)));
        p.setSpacingAfter(6);
        add(doc, p);
    }

    private static PdfPCell cell(Phrase phrase) {
        PdfPCell c = phrase == null ? new PdfPCell() : new PdfPCell(phrase);
        c.setBorder(PdfPCell.NO_BORDER);
        c.setPadding(4);
        return c;
    }

    private static void add(Document doc, Element e) {
        doc.add(e);
    }

    static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
