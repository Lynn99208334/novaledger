package com.example.novaledger.finance.importjob.statement.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.novaledger.common.exception.BusinessException;
import com.example.novaledger.common.exception.ErrorCode;
import com.example.novaledger.finance.creditcard.entity.UserCreditCard;
import com.example.novaledger.finance.creditcard.repository.CreditCardRepository;
import com.example.novaledger.finance.enums.ImportStatus;
import com.example.novaledger.finance.importjob.entity.UploadJob;
import com.example.novaledger.finance.importjob.statement.model.StatementLineType;
import com.example.novaledger.finance.importrecord.entity.ParsedRecord;
import com.example.novaledger.finance.importrecord.repository.ParsedRecordRepository;
import com.example.novaledger.finance.transaction.entity.Transaction;
import com.example.novaledger.finance.transaction.entity.TransactionItem;
import com.example.novaledger.finance.transaction.service.TransactionService;

/**
 * 確認匯入信用卡帳單：把待匯入的明細記到選定的信用卡。
 * 去重鍵在這裡才寫入（不在解析階段），所以上傳後沒確認，之後重傳仍可匯入。
 */
@Service
public class CardStatementRecordingService {

    public record Result(int imported, int duplicates) {}

    private final ParsedRecordRepository parsedRecordRepository;
    private final TransactionService transactionService;
    private final CreditCardRepository creditCardRepository;

    public CardStatementRecordingService(ParsedRecordRepository parsedRecordRepository,
                                         TransactionService transactionService,
                                         CreditCardRepository creditCardRepository) {
        this.parsedRecordRepository = parsedRecordRepository;
        this.transactionService = transactionService;
        this.creditCardRepository = creditCardRepository;
    }

    @Transactional
    public Result confirm(UploadJob job, List<ParsedRecord> records, Long tenantId, Long userId) {
        UserCreditCard card = creditCardRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(job.getCreditCardId(), tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CARD_001));

        Map<String, Integer> seen = new HashMap<>();
        int imported = 0;
        int duplicates = 0;
        for (ParsedRecord record : records) {
            String sameLine = record.getTransactionDate() + "|" + record.getPostingDate() + "|"
                    + record.getAmount().toPlainString();
            // 同帳單內第幾筆：同一天同店同金額的兩筆各有自己的鍵，都會保留
            int seq = seen.merge(sameLine, 1, Integer::sum);
            String key = dedupKey(job.getCreditCardId(), job.getStatementMonth(), sameLine, seq);

            if (parsedRecordRepository.existsByDedupKey(key)) {
                record.setImportStatus(ImportStatus.DUPLICATE);
                parsedRecordRepository.save(record);
                duplicates++;
                continue;
            }
            record.setDedupKey(key);
            recordTransaction(job, card, record, tenantId, userId);
            record.setImportStatus(ImportStatus.IMPORTED);
            parsedRecordRepository.save(record);
            imported++;
        }
        return new Result(imported, duplicates);
    }

    private void recordTransaction(UploadJob job, UserCreditCard card, ParsedRecord record,
                                   Long tenantId, Long userId) {
        StatementLineType type = StatementLineType.valueOf(record.getLineType());
        // 繳款不是支出，記成轉入讓卡片欠款減少；退款照一般信用卡退款（收入）減少欠款
        String txType = switch (type) {
            case PAYMENT -> "TRANSFER_IN";
            case REFUND -> "INCOME";
            case EXPENSE, FEE -> "EXPENSE";
        };
        BigDecimal amount = record.getAmount().abs();
        String memo = record.getDescription();
        if (record.getForeignCurrency() != null && record.getForeignAmount() != null) {
            memo = memo + "（" + record.getForeignCurrency() + " "
                    + record.getForeignAmount().toPlainString() + "）";
        }

        Transaction tx = new Transaction();
        tx.setTenantId(tenantId);
        tx.setUserId(userId);
        tx.setCreditCardId(job.getCreditCardId());
        tx.setTxTypeCode(txType);
        tx.setTransactionDate(record.getTransactionDate());
        tx.setTotalAmount(amount);
        tx.setCurrencyCode(card.getCurrencyCode());
        tx.setMemo(memo);

        TransactionItem item = new TransactionItem();
        item.setAmount(amount);
        item.setMemo(memo);
        if (type != StatementLineType.PAYMENT) {
            item.setCategoryId(record.getCategoryId());
        }
        transactionService.createTransaction(tx, List.of(item));
    }

    private String dedupKey(Long cardId, String month, String sameLine, int seq) {
        String raw = cardId + "|" + month + "|" + sameLine + "|" + seq;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
