package com.nuera.banking.card.unit;

import com.nuera.banking.card.model.dto.AccountDepositRequest;
import com.nuera.banking.card.model.dto.CardActivationRequest;
import com.nuera.banking.card.model.dto.CardIssuanceRequest;
import com.nuera.banking.card.model.dto.CardStatusUpdateRequest;
import com.nuera.banking.card.model.enums.AccountStatus;
import com.nuera.banking.card.model.enums.AccountType;
import com.nuera.banking.card.model.enums.CardStatus;
import com.nuera.banking.card.service.entity.AccountEntity;
import com.nuera.banking.card.service.entity.CardEntity;
import com.nuera.banking.card.service.exception.BankingException;
import com.nuera.banking.card.service.exception.ResourceNotFoundException;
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
import org.junit.jupiter.api.Disabled;

@ExtendWith(MockitoExtension.class)
@DisplayName("KAN-22 Upgrade Tests")
class NeuroUpgrade_KAN_22Test {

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

    private AccountEntity frozenAccount;
    private AccountEntity activeAccount;
    private CardEntity inactiveCard;
    private CardEntity activeCard;
    private CardEntity blockedCard;
    private CardEntity lostStolenCard;

    @BeforeEach
    void setUp() {
        frozenAccount = new AccountEntity(
                "acc-frozen",
                "1000123456",
                "cust-999",
                "Alice Bob",
                AccountType.CHECKING,
                BigDecimal.valueOf(1000.00),
                "USD",
                AccountStatus.FROZEN
        );

        activeAccount = new AccountEntity(
                "acc-active",
                "1000123457",
                "cust-999",
                "Alice Bob",
                AccountType.CHECKING,
                BigDecimal.valueOf(1000.00),
                "USD",
                AccountStatus.ACTIVE
        );

        inactiveCard = new CardEntity(
                "card-inactive",
                "tok-abc",
                "encrypted_pan",
                "hash_pan",
                "4111********1111",
                "acc-active",
                "Alice Bob",
                com.nuera.banking.card.model.enums.CardNetwork.VISA,
                CardSecurityUtils.hashCvv("123"),
                "12/28",
                BigDecimal.valueOf(1000)
        );
        inactiveCard.setCardStatus(CardStatus.INACTIVE);

        activeCard = new CardEntity(
                "card-active",
                "tok-def",
                "encrypted_pan",
                "hash_pan",
                "4111********2222",
                "acc-active",
                "Alice Bob",
                com.nuera.banking.card.model.enums.CardNetwork.VISA,
                CardSecurityUtils.hashCvv("456"),
                "12/28",
                BigDecimal.valueOf(1000)
        );
        activeCard.setCardStatus(CardStatus.ACTIVE);

        blockedCard = new CardEntity(
                "card-blocked",
                "tok-ghi",
                "encrypted_pan",
                "hash_pan",
                "4111********3333",
                "acc-active",
                "Alice Bob",
                com.nuera.banking.card.model.enums.CardNetwork.VISA,
                CardSecurityUtils.hashCvv("789"),
                "12/28",
                BigDecimal.valueOf(1000)
        );
        blockedCard.setCardStatus(CardStatus.BLOCKED);

        lostStolenCard = new CardEntity(
                "card-lost",
                "tok-jkl",
                "encrypted_pan",
                "hash_pan",
                "4111********4444",
                "acc-active",
                "Alice Bob",
                com.nuera.banking.card.model.enums.CardNetwork.VISA,
                CardSecurityUtils.hashCvv("012"),
                "12/28",
                BigDecimal.valueOf(1000)
        );
        lostStolenCard.setCardStatus(CardStatus.LOST_OR_STOLEN);
    }

    @Disabled("Quarantined by Central Neuro: a model-written test that disagrees with the application, a person must decide whether the test or the code is wrong. , NeuroUpgrade_KAN_22Test.testActivateAlreadyActiveOrBlockedCard, NeuroUpgrade_KAN_22Test.testUpdateLostStolenCard, NeuroUpgrade_KAN_22Test.testDepositToInactiv...")
    @Test
    @DisplayName("CardService line 50: Throws BankingException when issuing card for inactive account")
    void testIssueCardForInactiveAccount() {
        when(accountRepository.findById("acc-frozen")).thenReturn(Optional.of(frozenAccount));

        CardIssuanceRequest request = new CardIssuanceRequest();
        request.setAccountId("acc-frozen");
        request.setCardHolderName("Alice Bob");

        BankingException exception = assertThrows(BankingException.class, () -> {
            cardService.issueDebitCard(request);
        });

        assertEquals("Cannot issue debit card for inactive account", exception.getMessage());
        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, exception.getStatus());
    }

    @Test
    @DisplayName("CardService lines 98 & 101: Throws BankingException when activating already active or blocked/lost card")
    void testActivateAlreadyActiveOrBlockedCard() {
        when(cardRepository.findById("card-active")).thenReturn(Optional.of(activeCard));

        CardActivationRequest activationReq = new CardActivationRequest();
        activationReq.setCardId("card-active");
        activationReq.setCvv("456");
        activationReq.setPin("1234");

        BankingException exception1 = assertThrows(BankingException.class, () -> {
            cardService.activateDebitCard(activationReq);
        });

        assertEquals("Card is already active", exception1.getMessage());
        assertEquals(HttpStatus.CONFLICT, exception1.getStatus());

        when(cardRepository.findById("card-blocked")).thenReturn(Optional.of(blockedCard));

        activationReq.setCardId("card-blocked");
        BankingException exception2 = assertThrows(BankingException.class, () -> {
            cardService.activateDebitCard(activationReq);
        });

        assertEquals("Cannot activate a blocked or lost/stolen card", exception2.getMessage());
        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, exception2.getStatus());
    }

    @Test
    @DisplayName("CardService line 149: Throws BankingException when updating lost/stolen card")
    void testUpdateLostStolenCard() {
        when(cardRepository.findById("card-lost")).thenReturn(Optional.of(lostStolenCard));

        CardStatusUpdateRequest statusUpdateRequest = new CardStatusUpdateRequest();
        statusUpdateRequest.setStatus(CardStatus.FROZEN);

        BankingException exception = assertThrows(BankingException.class, () -> {
            cardService.updateCardStatus("card-lost", statusUpdateRequest);
        });

        assertEquals("Card is reported lost or stolen and cannot be updated", exception.getMessage());
        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, exception.getStatus());
    }

    @Test
    @DisplayName("AccountService line 64: Throws BankingException when depositing to inactive account")
    void testDepositToInactiveAccount() {
        when(accountRepository.findById("acc-frozen")).thenReturn(Optional.of(frozenAccount));

        AccountDepositRequest depositRequest = new AccountDepositRequest();
        depositRequest.setAmount(BigDecimal.valueOf(100.00));

        BankingException exception = assertThrows(BankingException.class, () -> {
            accountService.depositFunds("acc-frozen", depositRequest);
        });

        assertEquals("Cannot deposit into an inactive account", exception.getMessage());
        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, exception.getStatus());
    }
}