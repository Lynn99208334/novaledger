package com.example.novaledger.finance.importjob.statement.extract;

import java.awt.image.BufferedImage;

/**
 * 讀一小塊圖片（帳單的一列摘要）裡的文字。第一版實作是 Tesseract，之後可換別的。
 */
public interface OcrEngine {

    /**
     * @return 辨識出的文字；讀不到回空字串。引擎本身不能用時丟 BusinessException。
     */
    String recognize(BufferedImage image);
}
