package com.example.novaledger.finance.dashboard.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.YearMonth;

import org.junit.jupiter.api.Test;

class DashboardMonthRangeTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 1, 15);

    @Test
    void should_use_first_day_to_today_when_month_is_null() {
        var range = DashboardService.MonthRange.of(null, TODAY);
        assertThat(range.from()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(range.to()).isEqualTo(TODAY);
        assertThat(range.month()).isEqualTo(YearMonth.of(2027, 1));
    }

    @Test
    void should_use_whole_month_when_month_is_in_the_past() {
        var range = DashboardService.MonthRange.of(YearMonth.of(2026, 2), TODAY);
        assertThat(range.from()).isEqualTo(LocalDate.of(2026, 2, 1));
        assertThat(range.to()).isEqualTo(LocalDate.of(2026, 2, 28));
    }

    @Test
    void should_stop_at_today_when_month_is_current() {
        var range = DashboardService.MonthRange.of(YearMonth.of(2027, 1), TODAY);
        assertThat(range.to()).isEqualTo(TODAY);
    }

    @Test
    void should_fall_back_to_current_month_when_month_is_in_the_future() {
        var range = DashboardService.MonthRange.of(YearMonth.of(2027, 5), TODAY);
        assertThat(range.month()).isEqualTo(YearMonth.of(2027, 1));
    }
}
