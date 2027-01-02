package com.example.novaledger.finance.importjob.statement.service;

import java.io.IOException;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.springframework.stereotype.Service;

import com.example.novaledger.common.exception.BusinessException;
import com.example.novaledger.common.exception.ErrorCode;
import com.example.novaledger.finance.importjob.statement.extract.OcrEngine;
import com.example.novaledger.finance.importjob.statement.extract.PdfSummaryReader;
import com.example.novaledger.finance.importjob.statement.extract.PdfTextExtractor;
import com.example.novaledger.finance.importjob.statement.model.CardStatement;
import com.example.novaledger.finance.importjob.statement.model.StatementDocument;
import com.example.novaledger.finance.importjob.statement.parser.CardStatementParser;

/**
 * 信用卡 PDF 帳單：讀檔 → 抽字 → 選 parser → 逐列 OCR 摘要 → 核對。
 * 只負責讀出與核對，存進資料庫與對應信用卡是 PAC-198。
 */
@Service
public class CardStatementImportService {

    private final PdfTextExtractor extractor;
    private final OcrEngine ocrEngine;
    private final List<CardStatementParser> parsers;

    public CardStatementImportService(PdfTextExtractor extractor, OcrEngine ocrEngine,
                                      List<CardStatementParser> parsers) {
        this.extractor = extractor;
        this.ocrEngine = ocrEngine;
        this.parsers = parsers;
    }

    /**
     * @throws BusinessException 有密碼、不是 PDF／讀不出來、沒有支援的銀行格式、OCR 引擎不能用
     */
    public CardStatement readStatement(byte[] pdfBytes) {
        try (PDDocument pdf = Loader.loadPDF(pdfBytes)) {
            StatementDocument document = extractor.extract(pdf);
            CardStatementParser parser = parsers.stream()
                    .filter(p -> p.supports(document))
                    .findFirst()
                    .orElseThrow(() -> new BusinessException(ErrorCode.IMPORT_PDF_UNSUPPORTED));
            return parser.parse(document, new PdfSummaryReader(pdf, ocrEngine));
        } catch (InvalidPasswordException e) {
            throw new BusinessException(ErrorCode.IMPORT_PDF_ENCRYPTED);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.IMPORT_PDF_UNSUPPORTED);
        }
    }
}
