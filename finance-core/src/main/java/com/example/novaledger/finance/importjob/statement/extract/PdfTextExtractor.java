package com.example.novaledger.finance.importjob.statement.extract;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.springframework.stereotype.Component;

import com.example.novaledger.finance.importjob.statement.model.StatementDocument;
import com.example.novaledger.finance.importjob.statement.model.StatementWord;

/**
 * 用 PDFBox 抽出每個字詞與座標。日期、金額、英文抽得到；中文摘要（Type3 字型）抽不到，留給 OCR。
 */
@Component
public class PdfTextExtractor {

    /** 字與字之間超過這個距離（點）就算不同字詞 */
    private static final float WORD_GAP = 1.5f;

    public StatementDocument extract(PDDocument pdf) throws IOException {
        WordCollector collector = new WordCollector();
        collector.getText(pdf);
        return new StatementDocument(collector.words);
    }

    private static class WordCollector extends PDFTextStripper {
        private final List<StatementWord> words = new ArrayList<>();

        WordCollector() throws IOException {
            setSortByPosition(true);
        }

        @Override
        protected void writeString(String text, List<TextPosition> positions) {
            StringBuilder sb = new StringBuilder();
            float x0 = 0;
            float x1 = 0;
            float y = 0;
            boolean open = false;
            for (TextPosition t : positions) {
                String u = t.getUnicode();
                boolean gap = open && (t.getXDirAdj() - x1) > WORD_GAP;
                boolean space = " ".equals(u);
                if (open && (space || gap)) {
                    words.add(new StatementWord(getCurrentPageNo(), x0, x1, y, sb.toString()));
                    sb.setLength(0);
                    open = false;
                }
                if (space) {
                    continue;
                }
                if (!open) {
                    x0 = t.getXDirAdj();
                    open = true;
                }
                sb.append(u);
                x1 = t.getXDirAdj() + t.getWidthDirAdj();
                y = t.getYDirAdj();
            }
            if (open) {
                words.add(new StatementWord(getCurrentPageNo(), x0, x1, y, sb.toString()));
            }
        }
    }
}
