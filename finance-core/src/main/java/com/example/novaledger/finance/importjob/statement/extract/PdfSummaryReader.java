package com.example.novaledger.finance.importjob.statement.extract;

import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.IOException;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;

import com.example.novaledger.common.exception.BusinessException;
import com.example.novaledger.common.exception.ErrorCode;
import com.example.novaledger.finance.importjob.statement.parser.CardStatementParser;

/**
 * 把帳單一列的摘要區切成小圖交給 OCR。轉圖很慢（300 dpi），同一頁只轉一次；呼叫端一次只處理一份帳單。
 */
public class PdfSummaryReader implements CardStatementParser.SummaryReader {

    private static final float DPI = 300f;
    private static final float SCALE = DPI / 72f;
    /** 列高：基線上方與下方各留多少點 */
    private static final float ABOVE = 8f;
    private static final float BELOW = 3.5f;
    private static final int ENLARGE = 2;

    private final PDDocument pdf;
    private final OcrEngine ocr;
    private final PDFRenderer renderer;
    private int cachedPage = -1;
    private BufferedImage cachedImage;

    public PdfSummaryReader(PDDocument pdf, OcrEngine ocr) {
        this.pdf = pdf;
        this.ocr = ocr;
        this.renderer = new PDFRenderer(pdf);
    }

    @Override
    public String read(int page, float y, float xFrom, float xTo) {
        if (xTo <= xFrom) {
            return "";
        }
        BufferedImage pageImage = render(page);
        int x = clamp(Math.round(xFrom * SCALE), 0, pageImage.getWidth() - 1);
        int top = clamp(Math.round((y - ABOVE) * SCALE), 0, pageImage.getHeight() - 1);
        int w = clamp(Math.round((xTo - xFrom) * SCALE), 1, pageImage.getWidth() - x);
        int h = clamp(Math.round((ABOVE + BELOW) * SCALE), 1, pageImage.getHeight() - top);

        BufferedImage crop = pageImage.getSubimage(x, top, w, h);
        BufferedImage big = new BufferedImage(w * ENLARGE, h * ENLARGE, BufferedImage.TYPE_INT_RGB);
        var g = big.createGraphics();
        g.drawImage(crop.getScaledInstance(w * ENLARGE, h * ENLARGE, Image.SCALE_SMOOTH), 0, 0, null);
        g.dispose();
        return ocr.recognize(big);
    }

    private BufferedImage render(int page) {
        if (cachedPage != page) {
            try {
                cachedImage = renderer.renderImageWithDPI(page - 1, DPI);
                cachedPage = page;
            } catch (IOException e) {
                throw new BusinessException(ErrorCode.IMPORT_FILE_READ_FAILED);
            }
        }
        return cachedImage;
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(v, max));
    }
}
