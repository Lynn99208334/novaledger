package com.example.novaledger.finance.category;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.example.novaledger.finance.category.service.CategoryClassifier;

class CategoryClassifierTest {

    private final CategoryClassifier classifier = new CategoryClassifier();

    @Test
    void should_classify_common_merchants() {
        assertThat(classifier.classify("全家便利商店")).isEqualTo("飲食");
        assertThat(classifier.classify("7-ELEVEN 忠孝門市")).isEqualTo("飲食");
        assertThat(classifier.classify("遠通電收 eTag")).isEqualTo("交通");
        assertThat(classifier.classify("台灣高鐵")).isEqualTo("交通");
        assertThat(classifier.classify("蝦皮購物")).isEqualTo("購物");
        assertThat(classifier.classify("電費")).isEqualTo("居家生活");
        assertThat(classifier.classify("威秀影城")).isEqualTo("娛樂");
        assertThat(classifier.classify("某某牙醫診所")).isEqualTo("醫療健康");
        assertThat(classifier.classify("NETFLIX.COM")).isEqualTo("訂閱服務");
    }

    @Test
    void should_classify_chains_and_generic_shop_words() {
        assertThat(classifier.classify("連加＊Coupang")).isEqualTo("購物");
        assertThat(classifier.classify("某某超市")).isEqualTo("購物");
        assertThat(classifier.classify("POYA 寶雅")).isEqualTo("購物");
        assertThat(classifier.classify("某某購物中心")).isEqualTo("購物");
        assertThat(classifier.classify("拉亞漢堡")).isEqualTo("飲食");
        assertThat(classifier.classify("麥味登線上點餐")).isEqualTo("飲食");
        assertThat(classifier.classify("某某食堂")).isEqualTo("飲食");
        assertThat(classifier.classify("城市車旅")).isEqualTo("交通");
        assertThat(classifier.classify("某某汽車客運")).isEqualTo("交通");
        assertThat(classifier.classify("寶島眼鏡")).isEqualTo("醫療健康");
        assertThat(classifier.classify("連加＊Coupana9")).isEqualTo("購物");
        assertThat(classifier.classify("電信297")).isEqualTo("居家生活");
    }

    @Test
    void should_match_when_ocr_splits_a_name_with_spaces() {
        assertThat(classifier.classify("連加＊I K E A宜家家居")).isEqualTo("購物");
        assertThat(classifier.classify("OPE N錢包統一超 商")).isEqualTo("飲食");
    }

    @Test
    void should_ignore_payment_prefix_before_matching() {
        assertThat(classifier.classify("連加＊全家便利商店")).isEqualTo("飲食");
        assertThat(classifier.classify("街口電支*蝦皮購物")).isEqualTo("購物");
    }

    @Test
    void should_ignore_garbled_prefix_when_ocr_misreads_the_star() {
        assertThat(classifier.classify("連加雅全家便利商店")).isEqualTo("飲食");
    }

    @Test
    void should_not_match_keyword_inside_payment_prefix() {
        // 前綴「連加＊」裡的字不能影響分類
        assertThat(classifier.classify("連加＊不認識的店")).isEqualTo("其他支出");
    }

    @Test
    void should_prefer_longest_keyword_when_several_match() {
        assertThat(classifier.classify("UBER EATS")).isEqualTo("飲食");
        assertThat(classifier.classify("UBER TRIP")).isEqualTo("交通");
    }

    @Test
    void should_match_case_insensitive_and_full_width() {
        assertThat(classifier.classify("ｎｅｔｆｌｉｘ")).isEqualTo("訂閱服務");
        assertThat(classifier.classify("Spotify")).isEqualTo("訂閱服務");
    }

    @Test
    void should_fall_back_to_other_expense() {
        assertThat(classifier.classify("完全不認識的店")).isEqualTo("其他支出");
        assertThat(classifier.classify("")).isEqualTo("其他支出");
        assertThat(classifier.classify(null)).isEqualTo("其他支出");
    }
}
