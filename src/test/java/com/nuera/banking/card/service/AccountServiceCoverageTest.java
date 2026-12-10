package com.nuera.banking.card.service;

import com.nuera.banking.card.model.dto.AccountDepositRequest;
import com.nuera.banking.card.model.enums.AccountStatus;
import com.nuera.banking.card.model.enums.AccountType;
import com.nuera.banking.card.service.entity.AccountEntity;
import com.nuera.banking.card.service.exception.BankingException;
import com.nuera.banking.card.service.exception.ResourceNotFoundException;
import com.nuera.banking.card.service.repository.AccountRepository;
import com.nuera.banking.card.service.service.AccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AccountServiceCoverageTest {

    @Mock
    private AccountRepository accountRepository;

    @InjectMocks
    private AccountService accountService;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    void depositFunds_ShouldThrowBankingException_WhenAccountIsInactive() {
        // Given
        String accountId = "test-account-id";
        AccountDepositRequest request = new AccountDepositRequest(new BigDecimal("100.00"), "Test deposit");
        
        AccountEntity inactiveAccount = new AccountEntity();
        inactiveAccount.setAccountId(accountId);
        inactiveAccount.setStatus(AccountStatus.CLOSED); // Inactive status
        
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(inactiveAccount));

        // When & Then
        BankingException exception = assertThrows(BankingException.class, () -> {
            accountService.depositFunds(accountId, request);
        });
        
        assertEquals("Cannot deposit into an inactive account", exception.getMessage());
        
        verify(accountRepository, times(1)).findById(accountId);
        verify(accountRepository, never()).save(any());
    }
}
