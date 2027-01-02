package com.nuera.banking.card.unit;

import com.nuera.banking.card.model.dto.*;
import com.nuera.banking.card.model.enums.*;
import com.nuera.banking.card.service.controller.AccountController;
import com.nuera.banking.card.service.controller.CardController;
import com.nuera.banking.card.service.controller.TransactionController;
import com.nuera.banking.card.service.entity.AccountEntity;
import com.nuera.banking.card.service.entity.CardEntity;
import com.nuera.banking.card.service.entity.TransactionEntity;
import com.nuera.banking.card.service.exception.BankingException;
import com.nuera.banking.card.service.exception.GlobalExceptionHandler;
import com.nuera.banking.card.service.exception.ResourceNotFoundException;
import com.nuera.banking.card.service.service.AccountService;
import com.nuera.banking.card.service.service.CardService;
import com.nuera.banking.card.service.service.EncryptionService;
import com.nuera.banking.card.service.service.TransactionService;
import com.nuera.banking.card.service.util.CardSecurityUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Repo Coverage Unit Tests: Security, Exceptions, Controllers, Entities, DTOs")
class RepoCoverageUnitTest {

    @Test
    @DisplayName("EncryptionService encrypt/decrypt roundtrip")
    void testEncryptionService() {
        EncryptionService svc = new EncryptionService("12345678901234567890123456789012");
        String plain = "4111111111111234";
        String enc = svc.encrypt(plain);
        assertNotNull(enc);
        assertNotEquals(plain, enc);
        assertEquals(plain, svc.decrypt(enc));
    }

    @Test
    @DisplayName("CardSecurityUtils card generation, masking, CVV, PIN")
    void testCardSecurityUtils() {
        String cardNum = CardSecurityUtils.generateVisaCardNumber();
        assertNotNull(cardNum);
        assertTrue(cardNum.startsWith("4"));
        assertEquals(16, cardNum.length());

        String masked = CardSecurityUtils.maskCardNumber(cardNum);
        assertTrue(masked.endsWith(cardNum.substring(12)));

        String cvv = CardSecurityUtils.generateCvv();
        assertEquals(3, cvv.length());
        assertEquals(CardSecurityUtils.hashCvv(cvv), CardSecurityUtils.hashCvv(cvv));

        String pinHash = CardSecurityUtils.hashPin("1234");
        assertTrue(CardSecurityUtils.verifyPin("1234", pinHash));
        assertFalse(CardSecurityUtils.verifyPin("9999", pinHash));
    }

    @Test
    @DisplayName("GlobalExceptionHandler and BankingException all branches")
    void testExceptionsAndHandler() throws NoSuchMethodException {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/test");

        BankingException be = new BankingException("bad op", HttpStatus.CONFLICT);
        assertEquals(HttpStatus.CONFLICT, be.getStatus());
        assertEquals(HttpStatus.CONFLICT, handler.handleBankingException(be, req).getStatusCode());

        assertEquals(HttpStatus.NOT_FOUND,
                handler.handleResourceNotFound(new ResourceNotFoundException("missing"), req).getStatusCode());

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR,
                handler.handleGenericException(new RuntimeException("boom"), req).getStatusCode());

        BeanPropertyBindingResult binding = new BeanPropertyBindingResult(new AccountCreateRequest(), "req");
        binding.addError(new FieldError("req", "customerId", "must not be blank"));
        MethodParameter mp = new MethodParameter(
                AccountController.class.getDeclaredMethod("createAccount", AccountCreateRequest.class), 0);
        var valRes = handler.handleValidationException(new MethodArgumentNotValidException(mp, binding), req);
        assertEquals(HttpStatus.BAD_REQUEST, valRes.getStatusCode());
        assertNotNull(valRes.getBody());
        assertFalse(valRes.getBody().getDetails().isEmpty());
    }

    @Test
    @DisplayName("Controllers unit delegation")
    void testControllersUnit() {
        AccountService acctSvc = mock(AccountService.class);
        AccountController acctCtrl = new AccountController(acctSvc);
        AccountCreateRequest acreq = new AccountCreateRequest();
        AccountResponse aresp = new AccountResponse();
        when(acctSvc.createAccount(acreq)).thenReturn(aresp);
        when(acctSvc.getAccountById("a1")).thenReturn(aresp);
        AccountDepositRequest dreq = new AccountDepositRequest(BigDecimal.TEN, "USD");
        when(acctSvc.depositFunds("a1", dreq)).thenReturn(aresp);
        assertEquals(HttpStatus.CREATED, acctCtrl.createAccount(acreq).getStatusCode());
        assertEquals(HttpStatus.OK, acctCtrl.getAccountById("a1").getStatusCode());
        assertEquals(HttpStatus.OK, acctCtrl.depositFunds("a1", dreq).getStatusCode());

        CardService cardSvc = mock(CardService.class);
        CardController cardCtrl = new CardController(cardSvc);
        CardResponse cresp = new CardResponse();
        CardIssuanceRequest ireq = new CardIssuanceRequest();
        CardActivationRequest actReq = new CardActivationRequest();
        CardStatusUpdateRequest sreq = new CardStatusUpdateRequest(CardStatus.FROZEN, "test");
        CardControlsDto ctrlDto = new CardControlsDto(BigDecimal.valueOf(200));
        when(cardSvc.issueDebitCard(ireq)).thenReturn(cresp);
        when(cardSvc.activateDebitCard(actReq)).thenReturn(cresp);
        when(cardSvc.getCardById("c1")).thenReturn(cresp);
        when(cardSvc.getCardsByAccountId("a1")).thenReturn(List.of(cresp));
        when(cardSvc.freezeCard("c1")).thenReturn(cresp);
        when(cardSvc.unfreezeCard("c1")).thenReturn(cresp);
        when(cardSvc.updateCardStatus("c1", sreq)).thenReturn(cresp);
        when(cardSvc.updateControls("c1", ctrlDto)).thenReturn(cresp);
        assertEquals(HttpStatus.CREATED, cardCtrl.issueDebitCard(ireq).getStatusCode());
        assertEquals(HttpStatus.OK, cardCtrl.activateDebitCard("c1", actReq).getStatusCode());
        assertEquals(HttpStatus.OK, cardCtrl.getCardById("c1").getStatusCode());
        assertEquals(HttpStatus.OK, cardCtrl.getCardsByAccountId("a1").getStatusCode());
        assertEquals(HttpStatus.OK, cardCtrl.freezeCard("c1").getStatusCode());
        assertEquals(HttpStatus.OK, cardCtrl.unfreezeCard("c1").getStatusCode());
        assertEquals(HttpStatus.OK, cardCtrl.updateCardStatus("c1", sreq).getStatusCode());
        assertEquals(HttpStatus.OK, cardCtrl.updateControls("c1", ctrlDto).getStatusCode());

        TransactionService txSvc = mock(TransactionService.class);
        TransactionController txCtrl = new TransactionController(txSvc);
        TransactionAuthorizationRequest tareq = new TransactionAuthorizationRequest();
        TransactionAuthorizationResponse taresp = new TransactionAuthorizationResponse();
        TransactionResponse tresp = new TransactionResponse();
        when(txSvc.authorizeTransaction(tareq)).thenReturn(taresp);
        when(txSvc.getTransactionById("t1")).thenReturn(tresp);
        when(txSvc.getTransactionsForCard("c1")).thenReturn(List.of(tresp));
        when(txSvc.getTransactionsForAccount("a1")).thenReturn(List.of(tresp));
        assertEquals(HttpStatus.OK, txCtrl.authorizeTransaction(tareq).getStatusCode());
        assertEquals(HttpStatus.OK, txCtrl.getTransactionById("t1").getStatusCode());
        assertEquals(HttpStatus.OK, txCtrl.getTransactionsForCard("c1").getStatusCode());
        assertEquals(HttpStatus.OK, txCtrl.getTransactionsForAccount("a1").getStatusCode());
    }

    @Test
    @DisplayName("Entities and DTOs constructors/getters/setters")
    void testEntitiesAndDtos() {
        Instant now = Instant.now();
        AccountEntity acct = new AccountEntity();
        acct.setAccountId("a1");
        acct.setCustomerId("c1");
        acct.setCustomerName("Alice");
        acct.setAccountNumber("ACC123");
        acct.setAccountType(AccountType.SAVINGS);
        acct.setStatus(AccountStatus.ACTIVE);
        acct.setBalance(BigDecimal.TEN);
        acct.setAvailableBalance(BigDecimal.TEN);
        acct.setCurrency("USD");
        acct.setCreatedAt(now);
        acct.setUpdatedAt(now);
        assertEquals("a1", acct.getAccountId());
        assertEquals("Alice", acct.getCustomerName());
        assertEquals("ACC123", acct.getAccountNumber());
        assertEquals(AccountType.SAVINGS, acct.getAccountType());
        assertEquals(now, acct.getCreatedAt());
        assertEquals(now, acct.getUpdatedAt());

        CardEntity card = new CardEntity();
        card.setCardId("card1");
        card.setAccountId("a1");
        card.setCardType(CardType.DEBIT);
        card.setCardNetwork(CardNetwork.VISA);
        card.setCardStatus(CardStatus.ACTIVE);
        card.setCardHolderName("Alice");
        card.setDailyLimit(BigDecimal.valueOf(500));
        card.setCreatedAt(now);
        card.setUpdatedAt(now);
        assertEquals(CardType.DEBIT, card.getCardType());
        assertEquals(now, card.getCreatedAt());

        TransactionEntity tx = new TransactionEntity();
        tx.setTransactionId("tx1");
        tx.setCardId("card1");
        tx.setAccountId("a1");
        tx.setTransactionType(TransactionType.PURCHASE);
        tx.setChannel(TransactionChannel.POS);
        tx.setAmount(BigDecimal.ONE);
        tx.setCurrency("USD");
        tx.setMerchantName("Shop");
        tx.setStatus(TransactionStatus.APPROVED);
        assertEquals("tx1", tx.getTransactionId());
        assertEquals(TransactionChannel.POS, tx.getChannel());

        ErrorResponse err = new ErrorResponse(400, "Bad", "msg", "/p");
        err.setDetails(List.of("d1"));
        assertEquals(400, err.getStatus());
        assertEquals("Bad", err.getError());
        assertEquals("msg", err.getMessage());
        assertEquals("/p", err.getPath());
        assertEquals(1, err.getDetails().size());
        assertNotNull(err.getTimestamp());

        CardStatusUpdateRequest statusReq = new CardStatusUpdateRequest(CardStatus.BLOCKED, "lost");
        assertEquals(CardStatus.BLOCKED, statusReq.getStatus());
        assertEquals("lost", statusReq.getReason());

        CardControlsDto controls = new CardControlsDto(BigDecimal.valueOf(250));
        assertEquals(BigDecimal.valueOf(250), controls.getDailyLimit());

        AccountDepositRequest dep = new AccountDepositRequest(BigDecimal.valueOf(50), "USD");
        assertEquals(BigDecimal.valueOf(50), dep.getAmount());

        // Exercise remaining DTO getters/setters
        AccountCreateRequest acr = new AccountCreateRequest();
        acr.setCustomerId("c1"); acr.setCustomerName("Alice"); acr.setAccountType(AccountType.CHECKING);
        acr.setInitialDeposit(BigDecimal.TEN); acr.setCurrency("USD");
        assertEquals("c1", acr.getCustomerId()); assertEquals("Alice", acr.getCustomerName());
        assertEquals(AccountType.CHECKING, acr.getAccountType()); assertEquals("USD", acr.getCurrency());

        CardIssuanceRequest cir = new CardIssuanceRequest();
        cir.setAccountId("a1"); cir.setCardHolderName("Alice"); cir.setDailyLimit(BigDecimal.TEN);
        assertEquals("a1", cir.getAccountId()); assertEquals("Alice", cir.getCardHolderName());

        CardActivationRequest car = new CardActivationRequest();
        car.setCardId("card1"); car.setCvv("123"); car.setPin("4567");
        assertEquals("card1", car.getCardId()); assertEquals("123", car.getCvv()); assertEquals("4567", car.getPin());

        TransactionAuthorizationRequest tar = new TransactionAuthorizationRequest();
        tar.setCardNumber("4111"); tar.setPin("4567"); tar.setAmount(BigDecimal.TEN);
        tar.setCurrency("USD"); tar.setMerchantName("Shop"); tar.setChannel(TransactionChannel.POS);
        assertEquals("4111", tar.getCardNumber()); assertEquals("4567", tar.getPin());
        assertEquals("Shop", tar.getMerchantName()); assertEquals(TransactionChannel.POS, tar.getChannel());

        AccountResponse ar = new AccountResponse();
        ar.setAccountId("a1"); ar.setCustomerId("c1"); ar.setCustomerName("Alice");
        ar.setAccountNumber("ACC1"); ar.setAccountType(AccountType.CHECKING);
        ar.setStatus(AccountStatus.ACTIVE); ar.setBalance(BigDecimal.TEN); ar.setCurrency("USD");
        ar.setCreatedAt(now);
        assertEquals("ACC1", ar.getAccountNumber()); assertEquals(AccountStatus.ACTIVE, ar.getStatus());

        CardResponse cr = new CardResponse();
        cr.setCardId("card1"); cr.setAccountId("a1"); cr.setMaskedCardNumber("4111****1111");
        cr.setCardToken("tok"); cr.setCvv("123"); cr.setCardType(CardType.DEBIT);
        cr.setCardNetwork(CardNetwork.VISA); cr.setCardStatus(CardStatus.ACTIVE);
        cr.setCardHolderName("Alice"); cr.setDailyLimit(BigDecimal.TEN); cr.setCreatedAt(now);
        assertEquals("tok", cr.getCardToken()); assertEquals("123", cr.getCvv());

        TransactionResponse tr = new TransactionResponse();
        tr.setTransactionId("tx1"); tr.setCardId("card1"); tr.setAccountId("a1");
        tr.setTransactionType(TransactionType.PURCHASE); tr.setChannel(TransactionChannel.POS);
        tr.setAmount(BigDecimal.TEN); tr.setCurrency("USD"); tr.setMerchantName("Shop");
        tr.setStatus(TransactionStatus.APPROVED); tr.setCreatedAt(now);
        assertEquals("tx1", tr.getTransactionId()); assertEquals("Shop", tr.getMerchantName());

        TransactionAuthorizationResponse taresp = new TransactionAuthorizationResponse();
        taresp.setTransactionId("tx1"); taresp.setStatus(TransactionStatus.DECLINED);
        taresp.setDeclineReason(DeclineReason.INVALID_PIN); taresp.setMessage("bad pin");
        taresp.setAmount(BigDecimal.TEN); taresp.setCurrency("USD"); taresp.setTimestamp(now);
        assertEquals(DeclineReason.INVALID_PIN, taresp.getDeclineReason()); assertEquals("bad pin", taresp.getMessage());

        // Service unit coverage for deposit, getAccount, updateControls, updateCardStatus
        var acctRepo = mock(com.nuera.banking.card.service.repository.AccountRepository.class);
        AccountService realAcctSvc = new AccountService(acctRepo);
        when(acctRepo.findById("a1")).thenReturn(java.util.Optional.of(acct));
        when(acctRepo.save(org.mockito.ArgumentMatchers.any())).thenAnswer(i -> i.getArgument(0));
        assertEquals("a1", realAcctSvc.getAccountById("a1").getAccountId());
        assertEquals(0, BigDecimal.valueOf(60).compareTo(realAcctSvc.depositFunds("a1", dep).getBalance()));

        var cardRepo = mock(com.nuera.banking.card.service.repository.CardRepository.class);
        var encSvc = new EncryptionService("12345678901234567890123456789012");
        CardService realCardSvc = new CardService(cardRepo, acctRepo, encSvc);
        card.setCardToken("tok-1");
        when(cardRepo.findById("card1")).thenReturn(java.util.Optional.of(card));
        when(cardRepo.save(org.mockito.ArgumentMatchers.any())).thenAnswer(i -> i.getArgument(0));
        assertEquals(0, BigDecimal.valueOf(250).compareTo(realCardSvc.updateControls("card1", controls).getDailyLimit()));
        assertEquals(CardStatus.BLOCKED, realCardSvc.updateCardStatus("card1", statusReq).getCardStatus());

        var txRepo = mock(com.nuera.banking.card.service.repository.TransactionRepository.class);
        var realTxSvc = new TransactionService(txRepo, cardRepo, acctRepo);
        when(txRepo.findById("tx1")).thenReturn(java.util.Optional.of(tx));
        when(txRepo.findByCardIdOrderByTimestampDesc("card1")).thenReturn(List.of(tx));
        when(txRepo.findByAccountIdOrderByTimestampDesc("a1")).thenReturn(List.of(tx));
        assertEquals("tx1", realTxSvc.getTransactionById("tx1").getTransactionId());
        assertEquals(1, realTxSvc.getTransactionsForCard("card1").size());
        assertEquals(1, realTxSvc.getTransactionsForAccount("a1").size());
    }

    @Test
    @DisplayName("Branch coverage: null inputs, fallback defaults, inactive states, and lookup paths")
    void testMissedBranchesAcrossServicesAndSecurityUtils() {
        // 1. EncryptionService null branches
        EncryptionService enc = new EncryptionService("12345678901234567890123456789012");
        assertNull(enc.encrypt(null));
        assertNull(enc.decrypt(null));

        // 2. CardSecurityUtils null & edge branches
        assertNull(CardSecurityUtils.hashPin(null));
        assertNull(CardSecurityUtils.hashCardNumber(null));
        assertFalse(CardSecurityUtils.verifyPin(null, "hash"));
        assertFalse(CardSecurityUtils.verifyPin("1234", null));
        assertEquals("**** **** **** ****", CardSecurityUtils.maskCardNumber(null));
        assertEquals("**** **** **** ****", CardSecurityUtils.maskCardNumber("123"));
        assertEquals("**** **** **** 7890", CardSecurityUtils.maskCardNumber("1234567890"));
        assertNull(CardSecurityUtils.formatMaskedCardNumber(null));
        assertEquals("4111 **** **** 1111", CardSecurityUtils.formatMaskedCardNumber("4111 **** **** 1111"));
        assertEquals("4111 **** **** 1111", CardSecurityUtils.formatMaskedCardNumber("4111********1111"));
        assertEquals("short", CardSecurityUtils.formatMaskedCardNumber("short"));
        assertFalse(CardSecurityUtils.isValidLuhn(null));
        assertFalse(CardSecurityUtils.isValidLuhn("12345"));
        String validVisa = CardSecurityUtils.generateVisaCardNumber();
        assertTrue(CardSecurityUtils.isValidLuhn(validVisa));
        char flipped = validVisa.charAt(validVisa.length() - 1) == '0' ? '1' : '0';
        assertFalse(CardSecurityUtils.isValidLuhn(validVisa.substring(0, validVisa.length() - 1) + flipped));

        // 3. AccountService null initialDeposit & inactive account deposit
        var acctRepo = mock(com.nuera.banking.card.service.repository.AccountRepository.class);
        when(acctRepo.save(org.mockito.ArgumentMatchers.any())).thenAnswer(i -> i.getArgument(0));
        AccountService acctSvc = new AccountService(acctRepo);
        AccountCreateRequest nullDepositReq = new AccountCreateRequest();
        nullDepositReq.setCustomerId("c-null");
        nullDepositReq.setCustomerName("Null Deposit");
        nullDepositReq.setAccountType(AccountType.SAVINGS);
        nullDepositReq.setCurrency("USD");
        assertEquals(0, BigDecimal.ZERO.compareTo(acctSvc.createAccount(nullDepositReq).getBalance()));

        AccountEntity inactiveAcct = new AccountEntity("a-inact", "10000001", "c1", "Inact", AccountType.CHECKING, BigDecimal.TEN, "USD", AccountStatus.FROZEN);
        when(acctRepo.findById("a-inact")).thenReturn(java.util.Optional.of(inactiveAcct));
        AccountDepositRequest depReq = new AccountDepositRequest();
        depReq.setAmount(BigDecimal.TEN);
        assertThrows(BankingException.class, () -> acctSvc.depositFunds("a-inact", depReq));

        // 4. CardService inactive account, null optional fields, and activation state errors
        var cardRepo = mock(com.nuera.banking.card.service.repository.CardRepository.class);
        when(cardRepo.save(org.mockito.ArgumentMatchers.any())).thenAnswer(i -> i.getArgument(0));
        CardService cardSvc = new CardService(cardRepo, acctRepo, enc);

        CardIssuanceRequest inactIssue = new CardIssuanceRequest();
        inactIssue.setAccountId("a-inact");
        assertThrows(BankingException.class, () -> cardSvc.issueDebitCard(inactIssue));

        AccountEntity activeAcct = new AccountEntity("a-act", "10000002", "c2", "Active", AccountType.CHECKING, BigDecimal.valueOf(500), "EUR", AccountStatus.ACTIVE);
        when(acctRepo.findById("a-act")).thenReturn(java.util.Optional.of(activeAcct));
        CardIssuanceRequest defaultsIssue = new CardIssuanceRequest();
        defaultsIssue.setAccountId("a-act");
        defaultsIssue.setCurrency(null);
        defaultsIssue.setDailyLimit(null);
        CardResponse issued = cardSvc.issueDebitCard(defaultsIssue);
        assertEquals("ACCOUNT HOLDER", issued.getCardHolderName());
        assertEquals("EUR", issued.getCurrency());
        assertEquals(0, new BigDecimal("1000.00").compareTo(issued.getDailyLimit()));

        CardEntity activeCard = new CardEntity();
        activeCard.setCardId("c-act");
        activeCard.setAccountId("a-act");
        activeCard.setCardStatus(CardStatus.ACTIVE);
        when(cardRepo.findById("c-act")).thenReturn(java.util.Optional.of(activeCard));
        CardActivationRequest actReq = new CardActivationRequest();
        actReq.setCardId("c-act");
        assertThrows(BankingException.class, () -> cardSvc.activateDebitCard(actReq));

        CardEntity lostCard = new CardEntity();
        lostCard.setCardId("c-lost");
        lostCard.setCardStatus(CardStatus.LOST_OR_STOLEN);
        when(cardRepo.findById("c-lost")).thenReturn(java.util.Optional.of(lostCard));
        CardActivationRequest lostAct = new CardActivationRequest();
        lostAct.setCardId("c-lost");
        assertThrows(BankingException.class, () -> cardSvc.activateDebitCard(lostAct));

        // 5. TransactionService null fields, lookup by ID/hash, LOST_OR_STOLEN, PIN_TRIES_EXCEEDED, inactive/missing account
        var txRepo = mock(com.nuera.banking.card.service.repository.TransactionRepository.class);
        when(txRepo.save(org.mockito.ArgumentMatchers.any())).thenAnswer(i -> i.getArgument(0));
        TransactionService txSvc = new TransactionService(txRepo, cardRepo, acctRepo);

        TransactionAuthorizationRequest nullCardReq = new TransactionAuthorizationRequest();
        TransactionAuthorizationResponse missingResp = txSvc.authorizeTransaction(nullCardReq);
        assertEquals(DeclineReason.INVALID_CARD_DETAILS, missingResp.getDeclineReason());

        // Lookup via cardId + LOST_OR_STOLEN
        when(cardRepo.findByCardToken("c-lost")).thenReturn(java.util.Optional.empty());
        TransactionAuthorizationRequest lostTxReq = new TransactionAuthorizationRequest();
        lostTxReq.setCardNumber("c-lost");
        assertEquals(DeclineReason.CARD_BLOCKED, txSvc.authorizeTransaction(lostTxReq).getDeclineReason());

        // Lookup via cardNumberHash + 3rd wrong PIN -> PIN_TRIES_EXCEEDED + null account -> ACCOUNT_INACTIVE + null optional fields -> APPROVED
        CardEntity pinCard = new CardEntity();
        pinCard.setCardId("c-pin");
        pinCard.setAccountId("a-act");
        pinCard.setCardToken("tok-pin");
        pinCard.setCardStatus(CardStatus.ACTIVE);
        pinCard.setPinHash(CardSecurityUtils.hashPin("1234"));
        pinCard.setFailedPinAttempts(2);
        pinCard.setDailyLimit(BigDecimal.valueOf(1000));
        pinCard.setCurrency("USD");
        String rawPan = "4111111111111111";
        when(cardRepo.findByCardToken(rawPan)).thenReturn(java.util.Optional.empty());
        when(cardRepo.findById(rawPan)).thenReturn(java.util.Optional.empty());
        when(cardRepo.findByCardNumberHash(CardSecurityUtils.hashCardNumber(rawPan))).thenReturn(java.util.Optional.of(pinCard));

        TransactionAuthorizationRequest pinExceedReq = new TransactionAuthorizationRequest();
        pinExceedReq.setCardNumber(rawPan);
        pinExceedReq.setPin("9999");
        pinExceedReq.setAmount(BigDecimal.TEN);
        assertEquals(DeclineReason.PIN_TRIES_EXCEEDED, txSvc.authorizeTransaction(pinExceedReq).getDeclineReason());

        // Reset card to ACTIVE and test inactive/null linked account
        pinCard.setCardStatus(CardStatus.ACTIVE);
        pinCard.setFailedPinAttempts(1);
        when(acctRepo.findById("a-act")).thenReturn(java.util.Optional.empty());
        TransactionAuthorizationRequest noAcctReq = new TransactionAuthorizationRequest();
        noAcctReq.setCardNumber(rawPan);
        noAcctReq.setPin("1234");
        noAcctReq.setAmount(BigDecimal.TEN);
        assertEquals(DeclineReason.ACCOUNT_INACTIVE, txSvc.authorizeTransaction(noAcctReq).getDeclineReason());

        when(acctRepo.findById("a-act")).thenReturn(java.util.Optional.of(inactiveAcct));
        assertEquals(DeclineReason.ACCOUNT_INACTIVE, txSvc.authorizeTransaction(noAcctReq).getDeclineReason());

        // Approved with null currency, transactionType, channel
        when(acctRepo.findById("a-act")).thenReturn(java.util.Optional.of(activeAcct));
        TransactionAuthorizationResponse okDefaults = txSvc.authorizeTransaction(noAcctReq);
        assertEquals(TransactionStatus.APPROVED, okDefaults.getStatus());
        assertEquals("USD", okDefaults.getCurrency());
    }
}
