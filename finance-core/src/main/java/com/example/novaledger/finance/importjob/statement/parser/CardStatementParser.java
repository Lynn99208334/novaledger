package com.example.novaledger.finance.importjob.statement.parser;

import com.example.novaledger.finance.importjob.statement.model.CardStatement;
import com.example.novaledger.finance.importjob.statement.model.StatementDocument;

/**
 * 信用卡 PDF 帳單 parser。新增一家銀行就新增一個實作，流程與畫面不用動。
 */
public interface CardStatementParser {

    String bankCode();

    boolean supports(StatementDocument document);

    /**
     * @param summaryReader 讀某一列的中文摘要（OCR）；parser 自己不碰圖片
     */
    CardStatement parse(StatementDocument document, SummaryReader summaryReader);

    @FunctionalInterface
    interface SummaryReader {
        /**
         * @return 該區域的文字；讀不到回空字串
         */
        String read(int page, float y, float xFrom, float xTo);
    }
}
