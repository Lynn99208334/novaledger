package com.example.novaledger.finance.account.converter;

import com.example.novaledger.common.util.AesEncryptionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountNumberConverterTest {

    private final AccountNumberConverter converter = new AccountNumberConverter();

    @AfterEach
    void tearDown() {
        converter.setEncryptionService(null);
    }

    @Test
    void should_refuse_to_write_when_encryption_service_missing() {
        converter.setEncryptionService(null);

        assertThatThrownBy(() -> converter.convertToDatabaseColumn("1234567890123"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void should_allow_null_when_encryption_service_missing() {
        converter.setEncryptionService(null);

        assertThat(converter.convertToDatabaseColumn(null)).isNull();
    }

    @Test
    void should_encrypt_when_service_present() {
        converter.setEncryptionService(new AesEncryptionService("12345678901234567890123456789012"));

        String cipher = converter.convertToDatabaseColumn("1234567890123");

        assertThat(cipher).isNotEqualTo("1234567890123");
        assertThat(converter.convertToEntityAttribute(cipher)).isEqualTo("1234567890123");
    }
}
