package com.example.novaledger.finance.exchangerate.service;

import com.example.novaledger.finance.exchangerate.entity.ExchangeRate;
import com.example.novaledger.finance.exchangerate.repository.ExchangeRateRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CurrencyConverterTest {

    @Mock
    private ExchangeRateRepository exchangeRateRepository;

    @InjectMocks
    private CurrencyConverter currencyConverter;

    @Test
    void should_convert_mixed_currencies_to_twd_when_summing() {
        ExchangeRate usd = new ExchangeRate();
        usd.setRate(new BigDecimal("31.5"));
        when(exchangeRateRepository.findTopByBaseCurrencyAndQuoteCurrencyOrderByRateDateDesc("USD", "TWD"))
                .thenReturn(Optional.of(usd));

        Map<String, BigDecimal> byCurrency = new LinkedHashMap<>();
        byCurrency.put("USD", BigDecimal.TEN);
        byCurrency.put("TWD", BigDecimal.valueOf(100));

        assertThat(currencyConverter.toTwd(byCurrency)).isEqualByComparingTo(BigDecimal.valueOf(415));
    }

    @Test
    void should_return_zero_when_empty() {
        assertThat(currencyConverter.toTwd(Map.of())).isEqualByComparingTo(BigDecimal.ZERO);
    }
}
