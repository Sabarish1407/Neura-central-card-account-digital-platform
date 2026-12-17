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
        activeCard.setPinHash(CardSecurityUtils.hashPin("1234"));
    }

    @Test
    @DisplayName("KAN-25: Approve transaction that brings daily spending to exactly the limit")
    void testApproveTransactionAtExactDailyLimit() {
        // Given: Card has daily limit of 1000.00 and already spent 900.00 today
        when(cardRepository.findByCardToken("tok-001")).thenReturn(Optional.of(activeCard));
        when(accountRepository.findById("acc-001")).thenReturn(Optional.of(fundedAccount));
        
        // Mock existing approved transactions totaling 900.00
        TransactionEntity existingTx = new TransactionEntity();
        existingTx.setAmount(BigDecimal.valueOf(900.00));
        when(transactionRepository.findByCardIdAndStatusAndTimestampBetween(eq("card-001"), eq(TransactionStatus.APPROVED), any(), any()))
                .thenReturn(List.of(existingTx));
                
        when(transactionRepository.save(any(TransactionEntity.class))).thenAnswer(i -> i.getArgument(0));

        // When: Attempting a transaction for exactly 100.00 (900.00 + 100.00 = 1000.00, exactly the limit)
        TransactionAuthorizationRequest request = new TransactionAuthorizationRequest();
        request.setCardNumber("tok-001");
        request.setPin("1234");
        request.setAmount(BigDecimal.valueOf(100.00));
        request.setCurrency("USD");
        request.setMerchantName("Target");

        TransactionAuthorizationResponse response = transactionService.authorizeTransaction(request);

        // Then: Transaction should be approved (not declined)
        assertNotNull(response);
        assertTrue(response.isAuthorized());
        assertEquals(TransactionStatus.APPROVED, response.getStatus());
        assertEquals(DeclineReason.NONE, response.getDeclineReason());
        assertEquals("Transaction authorized successfully", response.getMessage());
        assertEquals(0, BigDecimal.valueOf(100.00).compareTo(response.getAmount()));
        
        // Verify account balance was reduced
        assertEquals(0, BigDecimal.valueOf(1900.00).compareTo(fundedAccount.getBalance()));
        
        // Verify the transaction was saved as approved
        verify(transactionRepository, times(1)).save(argThat(txn -> 
            txn.getStatus() == TransactionStatus.APPROVED && 
            txn.getAmount().compareTo(BigDecimal.valueOf(100.00)) == 0));
    }
}