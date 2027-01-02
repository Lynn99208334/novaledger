package com.example.novaledger.finance.importjob.statement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

import com.example.novaledger.common.exception.BusinessException;
import com.example.novaledger.common.exception.ErrorCode;
import com.example.novaledger.finance.importjob.statement.extract.OcrEngine;
import com.example.novaledger.finance.importjob.statement.extract.PdfTextExtractor;
import com.example.novaledger.finance.importjob.statement.model.CardStatement;
import com.example.novaledger.finance.importjob.statement.model.StatementLineType;
import com.example.novaledger.finance.importjob.statement.parser.CtbcCardStatementParser;

/** 用 PDFBox 現場產生假帳單 PDF（不用真實帳單）。 */
class CardStatementImportServiceTest {

    private static final float PAGE_HEIGHT = PDRectangle.A4.getHeight();
    private final OcrEngine fakeOcr = image -> "假店名";
    private final CardStatementImportService service = new CardStatementImportService(
            new PdfTextExtractor(), fakeOcr, List.of(new CtbcCardStatementParser()));

    private interface Drawer {
        void draw(PDPageContentStream cs) throws IOException;
    }

    private static void text(PDPageContentStream cs, PDType1Font font, float x, float yFromTop, String s)
            throws IOException {
        cs.beginText();
        cs.setFont(font, 6f);
        cs.newLineAtOffset(x, PAGE_HEIGHT - yFromTop);
        cs.showText(s);
        cs.endText();
    }

    private static byte[] pdf(Drawer drawer, boolean encrypt) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                drawer.draw(cs);
            }
            if (encrypt) {
                StandardProtectionPolicy policy = new StandardProtectionPolicy("owner", "secret", new AccessPermission());
                policy.setEncryptionKeyLength(128);
                doc.protect(policy);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    private static Drawer ctbcStatement() {
        return cs -> {
            PDType1Font f = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            text(cs, f, 32, 426, "https://ctbc.tw/abc");
            text(cs, f, 19, 56, "115/01/11");
            String[] nums = {"0", "300", "0", "0", "0", "+300"};
            for (int i = 0; i < nums.length; i++) {
                text(cs, f, 108 + i * 85, 56, nums[i]);
            }
            text(cs, f, 13, 106, "115/01/02");
            text(cs, f, 64, 106, "115/01/04");
            text(cs, f, 270, 106, "300");
            text(cs, f, 323, 106, "9349");
            text(cs, f, 377, 106, "TW");
        };
    }

    @Test
    void should_read_generated_statement_pdf_end_to_end() throws IOException {
        CardStatement s = service.readStatement(pdf(ctbcStatement(), false));

        assertThat(s.getBankCode()).isEqualTo("CTBC");
        assertThat(s.getNewCharges()).isEqualByComparingTo("300");
        assertThat(s.getLines()).hasSize(1);
        assertThat(s.getLines().get(0).getType()).isEqualTo(StatementLineType.EXPENSE);
        assertThat(s.getLines().get(0).getAmount()).isEqualByComparingTo("300");
        assertThat(s.getLines().get(0).getDescription()).isEqualTo("假店名");
        assertThat(s.isReconciled()).isTrue();
    }

    @Test
    void should_throw_encrypted_error_when_pdf_has_password() throws IOException {
        byte[] encrypted = pdf(ctbcStatement(), true);

        assertThatThrownBy(() -> service.readStatement(encrypted))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.IMPORT_PDF_ENCRYPTED);
    }

    @Test
    void should_throw_unsupported_error_when_bytes_are_not_pdf() {
        assertThatThrownBy(() -> service.readStatement("hello".getBytes()))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.IMPORT_PDF_UNSUPPORTED);
    }

    @Test
    void should_throw_unsupported_error_when_no_parser_recognizes_layout() throws IOException {
        byte[] other = pdf(cs -> text(cs, new PDType1Font(Standard14Fonts.FontName.HELVETICA), 20, 20, "hello"), false);

        assertThatThrownBy(() -> service.readStatement(other))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.IMPORT_PDF_UNSUPPORTED);
    }
}
