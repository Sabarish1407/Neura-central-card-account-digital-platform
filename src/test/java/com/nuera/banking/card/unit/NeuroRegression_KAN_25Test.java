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
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@org.mockito.junit.jupiter.MockitoSettings(strictness = org.mockito.quality.Strictness.LENIENT)
@DisplayName("Regression Tests for KAN-25: Daily Limit Boundary")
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
                BigDecimal.valueOf(1000.00) // Daily limit of ₹1,000
        );
        activeCard.setCardStatus(CardStatus.ACTIVE);
        activeCard.setPinHash(CardSecurityUtils.hashPin("1234")); // Salted BCrypt PIN
    }

    @Test
    @DisplayName("Approve transaction exactly at daily limit boundary (₹900 spent + ₹100 new = ₹1000 limit)")
    void testApproveAtDailyLimitBoundary() {
        when(cardRepository.findByCardToken("tok-001")).thenReturn(Optional.of(activeCard));
        when(accountRepository.findById("acc-001")).thenReturn(Optional.of(fundedAccount));
        
        // Mock existing transactions totaling ₹900
        TransactionEntity existingTx = new TransactionEntity();
        existingTx.setAmount(BigDecimal.valueOf(900.00));
        existingTx.setStatus(TransactionStatus.APPROVED);
        when(transactionRepository.findByCardIdAndStatusAndTimestampBetween(eq("card-001"), eq(TransactionStatus.APPROVED), any(), any()))
                .thenReturn(List.of(existingTx));
                
        when(transactionRepository.save(any(TransactionEntity.class))).thenAnswer(i -> i.getArgument(0));

        TransactionAuthorizationRequest request = new TransactionAuthorizationRequest();
        request.setCardNumber("tok-001");
        request.setPin("1234");
        request.setAmount(BigDecimal.valueOf(100.00)); // Exactly at the limit
        request.setCurrency("USD");
        request.setMerchantName("Test Merchant");

        TransactionAuthorizationResponse response = transactionService.authorizeTransaction(request);

        assertNotNull(response);
        assertTrue(response.isAuthorized());
        assertEquals(TransactionStatus.APPROVED, response.getStatus());
        assertEquals(DeclineReason.NONE, response.getDeclineReason());
        assertNotNull(response.getApprovalCode());
    }

    @Test
    @DisplayName("Decline transaction just over daily limit boundary (₹900 spent + ₹100.01 new > ₹1000 limit)")
    void testDeclineJustOverDailyLimitBoundary() {
        when(cardRepository.findByCardToken("tok-001")).thenReturn(Optional.of(activeCard));
        when(accountRepository.findById("acc-001")).thenReturn(Optional.of(fundedAccount));
        
        // Mock existing transactions totaling ₹900
        TransactionEntity existingTx = new TransactionEntity();
        existingTx.setAmount(BigDecimal.valueOf(900.00));
        existingTx.setStatus(TransactionStatus.APPROVED);
        when(transactionRepository.findByCardIdAndStatusAndTimestampBetween(eq("card-001"), eq(TransactionStatus.APPROVED), any(), any()))
                .thenReturn(List.of(existingTx));
                
        when(transactionRepository.save(any(TransactionEntity.class))).thenAnswer(i -> i.getArgument(0));

        TransactionAuthorizationRequest request = new TransactionAuthorizationRequest();
        request.setCardNumber("tok-001");
        request.setPin("1234");
        request.setAmount(BigDecimal.valueOf(100.01)); // Just over the limit
        request.setCurrency("USD");
        request.setMerchantName("Test Merchant");

        TransactionAuthorizationResponse response = transactionService.authorizeTransaction(request);

        assertNotNull(response);
        assertFalse(response.isAuthorized());
        assertEquals(TransactionStatus.DECLINED, response.getStatus());
        assertEquals(DeclineReason.EXCEEDS_DAILY_LIMIT, response.getDeclineReason());
        assertEquals("Transaction exceeds card daily spending limit.", response.getMessage());
    }
}