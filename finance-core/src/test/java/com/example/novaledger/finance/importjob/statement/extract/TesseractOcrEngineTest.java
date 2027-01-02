package com.example.novaledger.finance.importjob.statement.extract;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TesseractOcrEngineTest {

    @Test
    void should_join_words_and_average_confidence_when_parse_tsv() {
        String tsv = "level\tpage_num\tblock_num\tpar_num\tline_num\tword_num\tleft\ttop\twidth\theight\tconf\ttext\n"
                + "4\t1\t1\t1\t1\t0\t0\t0\t10\t10\t-1\t\n"
                + "5\t1\t1\t1\t1\t1\t0\t0\t10\t10\t90\t全\n"
                + "5\t1\t1\t1\t1\t2\t0\t0\t10\t10\t70\t家\n"
                + "5\t1\t1\t1\t1\t3\t0\t0\t10\t10\t80\tSTORE\n";

        TesseractOcrEngine.Result r = TesseractOcrEngine.parseTsv(tsv);

        assertThat(r.text()).isEqualTo("全家 STORE");
        assertThat(r.confidence()).isEqualTo(80.0);
    }

    @Test
    void should_return_empty_when_no_words() {
        TesseractOcrEngine.Result r = TesseractOcrEngine.parseTsv("level\ttext\n");

        assertThat(r.text()).isEmpty();
        assertThat(r.confidence()).isLessThan(0);
    }
}
