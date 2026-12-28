package com.nuera.banking.card.unit;

import com.nuera.banking.card.model.dto.TransactionAuthorizationRequest;
import com.nuera.banking.card.model.dto.TransactionAuthorizationResponse;
import com.nuera.banking.card.model.enums.*;
import com.nuera.banking.card.service.entity.AccountEntity;
import com.nuera.banking.card.service.entity.CardEntity;
import com.nuera.banking.card.service.entity.TransactionEntity;
import com.nuera.banking.card.service.repository.AccountRepository;
import com.nuera.banking.card.service.repository.CardRepository;
import com.nuera.banking.card.service.repository.TransactionRepository;
import com.nuera.banking.card.service.service.TransactionService;
import com.nuera.banking.card.service.util.CardSecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Regression Test for KAN-25: Daily Limit Edge Cases")
class NeuroRegression_KAN_25Test {

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private CardRepository cardRepository;

    @Mock
    private AccountRepository accountRepository;

    @InjectMocks
    private TransactionService transactionService;

    private CardEntity activeCard;
    private AccountEntity fundedAccount;

    @BeforeEach
    void setUp() {
        fundedAccount = new AccountEntity(
                "acc-001",
                "1000000001",
                "cust-1",
                "John Doe",
                AccountType.CHECKING,
                BigDecimal.valueOf(2000.00),
                "INR",
                AccountStatus.ACTIVE
        );

        activeCard = new CardEntity(
                "card-001",
                "tok-001",
                "encrypted_pan",
                CardSecurityUtils.hashCardNumber("4111222233334444"),
                "4111********4444",
                "acc-001",
                "John Doe",
                CardNetwork.VISA,
                CardSecurityUtils.hashCvv("123"),
                "12/28",
                BigDecimal.valueOf(1000.00) // Daily limit
        );
        activeCard.setCardStatus(CardStatus.ACTIVE);
        activeCard.setPinHash(CardSecurityUtils.hashPin("1234"));
    }

    @Test
    @DisplayName("Approve transaction exactly at daily limit boundary")
    void testApproveAtDailyLimitBoundary() {
        when(cardRepository.findByCardToken("tok-001")).thenReturn(Optional.of(activeCard));
        when(accountRepository.findById("acc-001")).thenReturn(Optional.of(fundedAccount));

        // Setup: ₹900 already spent today
        TransactionEntity existingTx = new TransactionEntity();
        existingTx.setAmount(BigDecimal.valueOf(900.00));
        existingTx.setStatus(TransactionStatus.APPROVED);
        existingTx.setTimestamp(Instant.now());

        Instant startOfDay = Instant.now().truncatedTo(ChronoUnit.DAYS);
        Instant endOfDay = startOfDay.plus(1, ChronoUnit.DAYS);

        when(transactionRepository.findByCardIdAndStatusAndTimestampBetween(
                eq("card-001"), eq(TransactionStatus.APPROVED), eq(startOfDay), eq(endOfDay)))
                .thenReturn(List.of(existingTx));

        when(transactionRepository.save(any(TransactionEntity.class))).thenAnswer(i -> {
            TransactionEntity txn = i.getArgument(0);
            if (txn.getStatus() == TransactionStatus.APPROVED) {
                fundedAccount.setBalance(fundedAccount.getBalance().subtract(txn.getAmount()));
            }
            return txn;
        });

        // Request: ₹100 more (exactly at limit)
        TransactionAuthorizationRequest request = new TransactionAuthorizationRequest();
        request.setCardNumber("tok-001");
        request.setPin("1234");
        request.setAmount(BigDecimal.valueOf(100.00));
        request.setCurrency("INR");
        request.setMerchantName("Test Merchant");

        TransactionAuthorizationResponse response = transactionService.authorizeTransaction(request);

        assertNotNull(response);
        assertTrue(response.isAuthorized());
        assertEquals(TransactionStatus.APPROVED, response.getStatus());
        assertEquals(0, BigDecimal.valueOf(1000.00).compareTo(
                existingTx.getAmount().add(response.getAmount())));
    }

    @Test
    @DisplayName("Decline transaction just over daily limit")
    void testDeclineJustOverDailyLimit() {
        when(cardRepository.findByCardToken("tok-001")).thenReturn(Optional.of(activeCard));

        // Setup: ₹900 already spent today
        TransactionEntity existingTx = new TransactionEntity();
        existingTx.setAmount(BigDecimal.valueOf(900.00));
        existingTx.setStatus(TransactionStatus.APPROVED);
        existingTx.setTimestamp(Instant.now());

        Instant startOfDay = Instant.now().truncatedTo(ChronoUnit.DAYS);
        Instant endOfDay = startOfDay.plus(1, ChronoUnit.DAYS);

        when(transactionRepository.findByCardIdAndStatusAndTimestampBetween(
                eq("card-001"), eq(TransactionStatus.APPROVED), eq(startOfDay), eq(endOfDay)))
                .thenReturn(List.of(existingTx));

        when(transactionRepository.save(any(TransactionEntity.class))).thenAnswer(i -> i.getArgument(0));

        // Request: ₹100.01 (just over the limit)
        TransactionAuthorizationRequest request = new TransactionAuthorizationRequest();
        request.setCardNumber("tok-001");
        request.setPin("1234");
        request.setAmount(BigDecimal.valueOf(100.01));
        request.setCurrency("INR");
        request.setMerchantName("Test Merchant");

        TransactionAuthorizationResponse response = transactionService.authorizeTransaction(request);

        assertNotNull(response);
        assertFalse(response.isAuthorized());
        assertEquals(TransactionStatus.DECLINED, response.getStatus());
        assertTrue(response.getDeclineReason() == DeclineReason.EXCEEDS_DAILY_LIMIT ||
                   response.getDeclineReason() == DeclineReason.DAILY_LIMIT_EXCEEDED);
    }
}