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
import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@org.mockito.junit.jupiter.MockitoSettings(strictness = org.mockito.quality.Strictness.LENIENT)
@DisplayName("Regression Test for KAN-25: Exact Daily Limit Authorization")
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
                "USD",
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
        activeCard.setPinHash(CardSecurityUtils.hashPin("1234")); // Salted BCrypt PIN
    }

    @Test
    @DisplayName("Approve transaction that brings daily spending to exactly the daily limit")
    void testApproveTransactionAtExactDailyLimit() {
        when(cardRepository.findByCardToken("tok-001")).thenReturn(Optional.of(activeCard));
        when(accountRepository.findById("acc-001")).thenReturn(Optional.of(fundedAccount));
        
        // Set up existing transactions that sum to 900.00
        TransactionEntity existingTx1 = new TransactionEntity();
        existingTx1.setAmount(BigDecimal.valueOf(400.00));
        existingTx1.setStatus(TransactionStatus.APPROVED);
        
        TransactionEntity existingTx2 = new TransactionEntity();
        existingTx2.setAmount(BigDecimal.valueOf(500.00));
        existingTx2.setStatus(TransactionStatus.APPROVED);

        when(transactionRepository.findByCardIdAndStatusAndTimestampBetween(eq("card-001"), eq(TransactionStatus.APPROVED), any(), any()))
                .thenReturn(Arrays.asList(existingTx1, existingTx2));
        when(transactionRepository.save(any(TransactionEntity.class))).thenAnswer(i -> i.getArgument(0));

        TransactionAuthorizationRequest request = new TransactionAuthorizationRequest();
        request.setCardNumber("tok-001");
        request.setPin("1234");
        request.setAmount(BigDecimal.valueOf(100.00)); // 900 + 100 = 1000 (exactly the limit)
        request.setCurrency("USD");
        request.setMerchantName("Target");

        TransactionAuthorizationResponse response = transactionService.authorizeTransaction(request);

        assertNotNull(response);
        assertTrue(response.isAuthorized());
        assertEquals(TransactionStatus.APPROVED, response.getStatus());
        assertEquals(DeclineReason.NONE, response.getDeclineReason());
        assertNotNull(response.getApprovalCode());
        assertEquals(0, BigDecimal.ZERO.compareTo(response.getRemainingDailyLimit())); // Should be 0 remaining
    }

    @Test
    @DisplayName("Decline transaction that exceeds daily spending limit")
    void testDeclineTransactionExceedingDailyLimit() {
        when(cardRepository.findByCardToken("tok-001")).thenReturn(Optional.of(activeCard));
        when(accountRepository.findById("acc-001")).thenReturn(Optional.of(fundedAccount));
        
        // Set up existing transactions that sum to 950.00
        TransactionEntity existingTx = new TransactionEntity();
        existingTx.setAmount(BigDecimal.valueOf(950.00));
        existingTx.setStatus(TransactionStatus.APPROVED);

        when(transactionRepository.findByCardIdAndStatusAndTimestampBetween(eq("card-001"), eq(TransactionStatus.APPROVED), any(), any()))
                .thenReturn(Collections.singletonList(existingTx));
        when(transactionRepository.save(any(TransactionEntity.class))).thenAnswer(i -> i.getArgument(0));

        TransactionAuthorizationRequest request = new TransactionAuthorizationRequest();
        request.setCardNumber("tok-001");
        request.setPin("1234");
        request.setAmount(BigDecimal.valueOf(60.00)); // 950 + 60 = 1010 (> 1000 limit)
        request.setCurrency("USD");
        request.setMerchantName("Walmart");

        TransactionAuthorizationResponse response = transactionService.authorizeTransaction(request);

        assertNotNull(response);
        assertFalse(response.isAuthorized());
        assertEquals(TransactionStatus.DECLINED, response.getStatus());
        assertEquals(DeclineReason.EXCEEDS_DAILY_LIMIT, response.getDeclineReason());
        assertNull(response.getRemainingDailyLimit());
        assertEquals("Transaction exceeds card daily spending limit.", response.getMessage());
    }
}