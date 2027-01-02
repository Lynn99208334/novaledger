package com.example.novaledger.finance.category.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * 依關鍵字把消費摘要歸到預設分類，跟銀行無關。規則在 resources/category-keywords.txt。
 * 比對前先去掉「連加＊」這類支付前綴和空白；多個關鍵字符合時取最長的；比對不到歸「其他支出」。
 */
@Component
public class CategoryClassifier {

    public static final String FALLBACK = "其他支出";
    private static final String RULES_FILE = "category-keywords.txt";
    /** 支付前綴最多出現在前幾個字；OCR 常把「＊」讀成別的字，所以也處理沒有「*」的情況 */
    private static final int PREFIX_MAX_LENGTH = 8;
    private static final Pattern STAR = Pattern.compile("[*＊]");
    private static final List<String> KNOWN_PREFIXES = List.of("連加", "街口電支", "街口", "悠遊付", "全支付", "歐付寶",
            "橘子支付", "LINE PAY", "LINEPAY", "PCHOMEPAY", "ICASH PAY", "全盈+PAY");

    private record Rule(String category, String keyword) {
    }

    private final List<Rule> rules;

    public CategoryClassifier() {
        this.rules = loadRules();
    }

    /**
     * @return 預設分類名稱
     */
    public String classify(String description) {
        if (description == null || description.isBlank()) {
            return FALLBACK;
        }
        String text = removeSpaces(stripPaymentPrefix(normalize(description)));
        Rule best = null;
        for (Rule rule : rules) {
            if (text.contains(rule.keyword()) && (best == null || rule.keyword().length() > best.keyword().length())) {
                best = rule;
            }
        }
        return best == null ? FALLBACK : best.category();
    }

    private static String normalize(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFKC).toUpperCase(Locale.ROOT).strip();
    }

    /** OCR 常把店名拆開（「I K E A」），比對時摘要和關鍵字都不看空白。 */
    private static String removeSpaces(String s) {
        return s.replaceAll("\\s+", "");
    }

    /** 「連加＊全家」→「全家」；OCR 把＊讀錯時（「連加雅全家」），已知前綴後面多出的一個雜字也去掉。 */
    private static String stripPaymentPrefix(String text) {
        var star = STAR.matcher(text);
        if (star.find() && star.start() < PREFIX_MAX_LENGTH) {
            return text.substring(star.end()).strip();
        }
        for (String prefix : KNOWN_PREFIXES) {
            if (text.startsWith(prefix) && text.length() > prefix.length() + 1) {
                return text.substring(prefix.length() + 1).strip();
            }
        }
        return text;
    }

    private static List<Rule> loadRules() {
        List<Rule> list = new ArrayList<>();
        try (InputStream in = CategoryClassifier.class.getClassLoader().getResourceAsStream(RULES_FILE)) {
            if (in == null) {
                throw new IllegalStateException("找不到分類規則檔 " + RULES_FILE);
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] parts = line.split("\t", 2);
                if (parts.length < 2) {
                    continue;
                }
                for (String keyword : parts[1].split(",")) {
                    String k = removeSpaces(normalize(keyword));
                    if (!k.isEmpty()) {
                        list.add(new Rule(parts[0].strip(), k));
                    }
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("讀取分類規則檔失敗", e);
        }
        return list;
    }
}
