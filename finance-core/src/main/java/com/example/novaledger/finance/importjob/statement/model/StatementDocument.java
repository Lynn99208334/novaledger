package com.example.novaledger.finance.importjob.statement.model;

import java.util.List;

/**
 * 一份 PDF 帳單抽出來的字詞。parser 只看這個，不碰 PDF 函式庫，測試可以直接組假資料。
 */
public record StatementDocument(List<StatementWord> words) {
}
