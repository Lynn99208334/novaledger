package com.example.novaledger.finance.exchangerate.service;

import com.example.novaledger.finance.exchangerate.repository.ExchangeRateRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把不同幣別的金額依「最新匯率」換算成 TWD，與總資產的換算方式一致。
 * 查無匯率時當 1（沿用既有行為）。
 */
@Component
public class CurrencyConverter {

    private static final String BASE_CURRENCY = "TWD";

    private final ExchangeRateRepository exchangeRateRepository;

    public CurrencyConverter(ExchangeRateRepository exchangeRateRepository) {
        this.exchangeRateRepository = exchangeRateRepository;
    }

    public BigDecimal toTwd(Map<String, BigDecimal> amountByCurrency) {
        BigDecimal total = BigDecimal.ZERO;
        for (Map.Entry<String, BigDecimal> e : amountByCurrency.entrySet()) {
            total = total.add(e.getValue().multiply(getRateToTwd(e.getKey())));
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    /** 把 repository 依幣別分組的結果 [currencyCode, sum] 換算成 TWD。 */
    public BigDecimal rowsToTwd(List<Object[]> rows) {
        Map<String, BigDecimal> byCurrency = new LinkedHashMap<>();
        for (Object[] row : rows) {
            byCurrency.merge((String) row[0], (BigDecimal) row[1], BigDecimal::add);
        }
        return toTwd(byCurrency);
    }

    public BigDecimal getRateToTwd(String currency) {
        if (BASE_CURRENCY.equals(currency)) {
            return BigDecimal.ONE;
        }
        return exchangeRateRepository
                .findTopByBaseCurrencyAndQuoteCurrencyOrderByRateDateDesc(currency, BASE_CURRENCY)
                .map(er -> er.getRate())
                .orElse(BigDecimal.ONE);
    }
}
