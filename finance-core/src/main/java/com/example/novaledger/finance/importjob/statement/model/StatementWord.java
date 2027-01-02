package com.example.novaledger.finance.importjob.statement.model;

/**
 * PDF 上的一個字詞與座標（點數，原點在頁面左上）。x0／x1 是左右邊界，y 是文字基線。
 */
public record StatementWord(int page, float x0, float x1, float y, String text) {
}
