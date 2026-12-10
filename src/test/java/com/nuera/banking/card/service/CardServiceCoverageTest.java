package com.nuera.banking.card.service;

import com.nuera.banking.card.model.dto.CardActivationRequest;
import com.nuera.banking.card.model.dto.CardIssuanceRequest;
import com.nuera.banking.card.model.dto.CardStatusUpdateRequest;
import com.nuera.banking.card.model.enums.AccountStatus;
import com.nuera.banking.card.model.enums.CardStatus;
import com.nuera.banking.card.service.entity.AccountEntity;
import com.nuera.banking.card.service.entity.CardEntity;
import com.nuera.banking.card.service.exception.BankingException;
import com.nuera.banking.card.service.exception.ResourceNotFoundException;
import com.nuera.banking.card.service.repository.AccountRepository;
import com.nuera.banking.card.service.repository.CardRepository;
import com.nuera.banking.card.service.service.CardService;
import com.nuera.banking.card.service.service.EncryptionService;
import com.nuera.banking.card.service.util.CardSecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CardServiceCoverageTest {

    @Mock
    private CardRepository cardRepository;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private EncryptionService encryptionService;

    @InjectMocks
    private CardService cardService;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    void issueDebitCard_ShouldThrowBankingException_WhenAccountIsInactive() {
        // Given
        CardIssuanceRequest request = new CardIssuanceRequest();
        request.setAccountId("test-account-id");
        request.setCardHolderName("Test Holder");
        request.setCurrency("USD");
        request.setDailyLimit(new BigDecimal("1000.00"));

        AccountEntity inactiveAccount = new AccountEntity();
        inactiveAccount.setAccountId("test-account-id");
        inactiveAccount.setStatus(AccountStatus.CLOSED); // Inactive status

        when(accountRepository.findById("test-account-id")).thenReturn(Optional.of(inactiveAccount));

        // When & Then
        BankingException exception = assertThrows(BankingException.class, () -> {
            cardService.issueDebitCard(request);
        });

        assertEquals("Cannot issue debit card for inactive account", exception.getMessage());

        verify(accountRepository, times(1)).findById("test-account-id");
        verify(cardRepository, never()).save(any());
    }

    @Test
    void activateDebitCard_ShouldThrowBankingException_WhenCardIsBlockedOrStolen() {
        // Given
        CardActivationRequest request = new CardActivationRequest();
        request.setCardId("test-card-id");
        request.setCvv("123");
        request.setPin("1234");

        CardEntity blockedCard = new CardEntity();
        blockedCard.setCardId("test-card-id");
        blockedCard.setCardStatus(CardStatus.BLOCKED); // Blocked status
        blockedCard.setCvvHash(CardSecurityUtils.hashCvv("123")); // Valid CVV hash

        when(cardRepository.findById("test-card-id")).thenReturn(Optional.of(blockedCard));

        // When & Then
        BankingException exception = assertThrows(BankingException.class, () -> {
            cardService.activateDebitCard(request);
        });

        assertEquals("Cannot activate a blocked or lost/stolen card", exception.getMessage());

        verify(cardRepository, times(1)).findById("test-card-id");
        verify(cardRepository, never()).save(any());
    }

    @Test
    void updateCardStatus_ShouldThrowBankingException_WhenCardIsLostOrStolen() {
        // Given
        String cardId = "test-card-id";
        CardStatusUpdateRequest request = new CardStatusUpdateRequest();
        request.setStatus(CardStatus.FROZEN);

        CardEntity lostCard = new CardEntity();
        lostCard.setCardId(cardId);
        lostCard.setCardStatus(CardStatus.LOST_OR_STOLEN); // Lost/Stolen status

        when(cardRepository.findById(cardId)).thenReturn(Optional.of(lostCard));

        // When & Then
        BankingException exception = assertThrows(BankingException.class, () -> {
            cardService.updateCardStatus(cardId, request);
        });

        assertEquals("Card is reported lost or stolen and cannot be updated", exception.getMessage());

        verify(cardRepository, times(1)).findById(cardId);
        verify(cardRepository, never()).save(any());
    }
}
