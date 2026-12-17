package com.nuera.banking.card.unit;

import com.nuera.banking.card.model.dto.*;
import com.nuera.banking.card.model.enums.AccountStatus;
import com.nuera.banking.card.model.enums.AccountType;
import com.nuera.banking.card.model.enums.CardStatus;
import com.nuera.banking.card.model.enums.CardType;
import com.nuera.banking.card.service.entity.AccountEntity;
import com.nuera.banking.card.service.entity.CardEntity;
import com.nuera.banking.card.service.exception.BankingException;
import com.nuera.banking.card.service.repository.AccountRepository;
import com.nuera.banking.card.service.repository.CardRepository;
import com.nuera.banking.card.service.service.AccountService;
import com.nuera.banking.card.service.service.CardService;
import com.nuera.banking.card.service.service.EncryptionService;
import com.nuera.banking.card.service.util.CardSecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Neuro Upgrade KAN-26 Test Coverage")
class NeuroUpgrade_KAN_26Test {

    @Mock
    private CardRepository cardRepository;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private EncryptionService encryptionService;

    @InjectMocks
    private CardService cardService;

    @InjectMocks
    private AccountService accountService;

    private AccountEntity inactiveAccount;
    private CardEntity blockedCard;
    private CardEntity lostStolenCard;
    private CardEntity activeCard;

    @BeforeEach
    void setUp() {
        inactiveAccount = new AccountEntity(
                "acc-inactive",
                "1000111111",
                "cust-1",
                "Inactive User",
                AccountType.CHECKING,
                BigDecimal.valueOf(500.00),
                "USD",
                AccountStatus.FROZEN
        );

        blockedCard = new CardEntity();
        blockedCard.setCardId("card-blocked");
        blockedCard.setCardStatus(CardStatus.BLOCKED);
        blockedCard.setCvvHash("dummy-hash");

        lostStolenCard = new CardEntity();
        lostStolenCard.setCardId("card-lost");
        lostStolenCard.setCardStatus(CardStatus.LOST_OR_STOLEN);
        lostStolenCard.setCvvHash("dummy-hash");

        activeCard = new CardEntity();
        activeCard.setCardId("card-active");
        activeCard.setCardStatus(CardStatus.ACTIVE);
        activeCard.setCvvHash("dummy-hash");
    }

    @Test
    @DisplayName("CardService.issueDebitCard throws BankingException for inactive account (line 50)")
    void testIssueDebitCard_InactiveAccount_ThrowsBankingException() {
        when(accountRepository.findById("acc-inactive")).thenReturn(Optional.of(inactiveAccount));

        CardIssuanceRequest request = new CardIssuanceRequest();
        request.setAccountId("acc-inactive");
        request.setCardHolderName("Test Holder");

        BankingException exception = assertThrows(BankingException.class, () -> cardService.issueDebitCard(request));
        assertEquals(HttpStatus.valueOf(422).value(), exception.getStatus().value());
        assertEquals("Cannot issue debit card for inactive account", exception.getMessage());
    }

    @Test
    @DisplayName("CardService.activateDebitCard throws BankingException for blocked card (line 101)")
    void testActivateDebitCard_BlockedCard_ThrowsBankingException() {
        when(cardRepository.findById("card-blocked")).thenReturn(Optional.of(blockedCard));

        CardActivationRequest request = new CardActivationRequest();
        request.setCardId("card-blocked");
        request.setCvv("123");
        request.setPin("1234");

        BankingException exception = assertThrows(BankingException.class, () -> cardService.activateDebitCard(request));
        assertEquals(HttpStatus.valueOf(422).value(), exception.getStatus().value());
        assertEquals("Cannot activate a blocked or lost/stolen card", exception.getMessage());
    }

    @Test
    @DisplayName("CardService.updateCardStatus throws BankingException for lost/stolen card (line 149)")
    void testUpdateCardStatus_LostStolenCard_ThrowsBankingException() {
        when(cardRepository.findById("card-lost")).thenReturn(Optional.of(lostStolenCard));

        CardStatusUpdateRequest request = new CardStatusUpdateRequest();
        request.setStatus(CardStatus.ACTIVE);

        BankingException exception = assertThrows(BankingException.class, () -> cardService.updateCardStatus("card-lost", request));
        assertEquals(HttpStatus.valueOf(422).value(), exception.getStatus().value());
        assertEquals("Card is reported lost or stolen and cannot be updated", exception.getMessage());
    }

    @Test
    @DisplayName("AccountService.depositFunds throws BankingException for inactive account (line 64)")
    void testDepositFunds_InactiveAccount_ThrowsBankingException() {
        when(accountRepository.findById("acc-inactive")).thenReturn(Optional.of(inactiveAccount));

        AccountDepositRequest request = new AccountDepositRequest();
        request.setAmount(BigDecimal.valueOf(100.00));

        BankingException exception = assertThrows(BankingException.class, () -> accountService.depositFunds("acc-inactive", request));
        assertEquals(HttpStatus.valueOf(422).value(), exception.getStatus().value());
        assertEquals("Cannot deposit into an inactive account", exception.getMessage());
    }
}