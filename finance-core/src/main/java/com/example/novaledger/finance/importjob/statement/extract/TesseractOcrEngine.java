package com.example.novaledger.finance.importjob.statement.extract;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.example.novaledger.common.exception.BusinessException;
import com.example.novaledger.common.exception.ErrorCode;

/**
 * 呼叫本機的 tesseract 指令（chi_tra）。圖片在本機處理，不送外部服務。
 * 同一格用單行（psm 7）與單字（psm 13）各跑一次，挑 Tesseract 自己給的平均信心較高的那個。
 */
@Component
public class TesseractOcrEngine implements OcrEngine {

    private static final Logger log = LoggerFactory.getLogger(TesseractOcrEngine.class);
    private static final int[] PAGE_SEG_MODES = {7, 13};
    private static final Pattern CJK_GAP = Pattern.compile("(?<=[\\p{IsHan}\\p{IsPunctuation}]) (?=[\\p{IsHan}\\p{IsPunctuation}])");

    private final String executable;
    private final String language;
    private final long timeoutSeconds;

    public TesseractOcrEngine(
            @Value("${novaledger.ocr.tesseract-path:tesseract}") String executable,
            @Value("${novaledger.ocr.language:chi_tra}") String language,
            @Value("${novaledger.ocr.timeout-seconds:30}") long timeoutSeconds) {
        this.executable = executable;
        this.language = language;
        this.timeoutSeconds = timeoutSeconds;
    }

    @Override
    public String recognize(BufferedImage image) {
        byte[] png = toPng(image);
        String best = "";
        double bestConfidence = -1;
        for (int psm : PAGE_SEG_MODES) {
            String tsv = runTesseract(png, psm);
            Result r = parseTsv(tsv);
            if (r.confidence > bestConfidence && !r.text.isBlank()) {
                best = r.text;
                bestConfidence = r.confidence;
            }
        }
        return best;
    }

    private String runTesseract(byte[] png, int psm) {
        List<String> cmd = List.of(executable, "stdin", "stdout", "-l", language, "--psm", String.valueOf(psm), "tsv");
        Process process;
        try {
            process = new ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        } catch (IOException e) {
            log.error("無法啟動 tesseract（{}）", executable);
            throw new BusinessException(ErrorCode.IMPORT_PDF_OCR_UNAVAILABLE);
        }
        try {
            try (OutputStream in = process.getOutputStream()) {
                in.write(png);
            }
            byte[] out = process.getInputStream().readAllBytes();
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                log.warn("tesseract 逾時，這一格略過");
                return "";
            }
            return process.exitValue() == 0 ? new String(out, StandardCharsets.UTF_8) : "";
        } catch (IOException e) {
            return "";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            return "";
        }
    }

    private static byte[] toPng(BufferedImage image) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ImageIO.write(image, "png", bos);
            return bos.toByteArray();
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.IMPORT_FILE_READ_FAILED);
        }
    }

    record Result(String text, double confidence) {
    }

    /** tsv 欄位：level page block par line word left top width height conf text；只取 level 5（字詞）。 */
    static Result parseTsv(String tsv) {
        StringBuilder text = new StringBuilder();
        double sum = 0;
        int count = 0;
        for (String line : tsv.split("\n")) {
            String[] cols = line.split("\t", -1);
            if (cols.length < 12 || !"5".equals(cols[0])) {
                continue;
            }
            String word = cols[11].strip();
            if (word.isEmpty()) {
                continue;
            }
            double conf;
            try {
                conf = Double.parseDouble(cols[10]);
            } catch (NumberFormatException e) {
                continue;
            }
            if (text.length() > 0) {
                text.append(' ');
            }
            text.append(word);
            sum += conf;
            count++;
        }
        String joined = CJK_GAP.matcher(text).replaceAll("");
        return new Result(joined, count == 0 ? -1 : sum / count);
    }
}
