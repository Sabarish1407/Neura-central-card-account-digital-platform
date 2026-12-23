package com.nuera.banking.card.e2e;

import com.nuera.banking.card.model.dto.*;
import com.nuera.banking.card.model.enums.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Tag("neuro-post-deploy")
@DisplayName("Complete Repository E2E Tests")
class CompleteRepoE2ETest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private AccountResponse createAccount(String customerId, BigDecimal initialDeposit) {
        AccountCreateRequest req = new AccountCreateRequest();
        req.setCustomerId(customerId);
        req.setCustomerName("E2E Customer " + customerId);
        req.setAccountType(AccountType.CHECKING);
        req.setInitialDeposit(initialDeposit);
        req.setCurrency("USD");
        ResponseEntity<AccountResponse> res = restTemplate.postForEntity(url("/api/v1/accounts"), req, AccountResponse.class);
        assertEquals(HttpStatus.CREATED, res.getStatusCode());
        assertNotNull(res.getBody());
        return res.getBody();
    }

    private CardResponse issueAndActivateCard(String accountId, BigDecimal dailyLimit, String pin) {
        CardIssuanceRequest issueReq = new CardIssuanceRequest();
        issueReq.setAccountId(accountId);
        issueReq.setCardHolderName("E2E Holder");
        issueReq.setDailyLimit(dailyLimit);
        ResponseEntity<CardResponse> issueRes = restTemplate.postForEntity(url("/api/v1/cards/issue"), issueReq, CardResponse.class);
        assertEquals(HttpStatus.CREATED, issueRes.getStatusCode());
        CardResponse issued = issueRes.getBody();
        assertNotNull(issued);

        CardActivationRequest actReq = new CardActivationRequest();
        actReq.setCardId(issued.getCardId());
        actReq.setCvv(issued.getCvv());
        actReq.setPin(pin);
        ResponseEntity<CardResponse> actRes = restTemplate.postForEntity(
                url("/api/v1/cards/" + issued.getCardId() + "/activate"), actReq, CardResponse.class);
        assertEquals(HttpStatus.OK, actRes.getStatusCode());
        assertNotNull(actRes.getBody());
        assertEquals(CardStatus.ACTIVE, actRes.getBody().getCardStatus());
        return issued;
    }

    @Test
    @DisplayName("Health and OpenAPI endpoints are reachable")
    void testHealthAndOpenApiEndpoints() {
        ResponseEntity<Map> health = restTemplate.getForEntity(url("/actuator/health"), Map.class);
        assertEquals(HttpStatus.OK, health.getStatusCode());
        assertNotNull(health.getBody());
        assertEquals("UP", health.getBody().get("status"));

        ResponseEntity<String> docs = restTemplate.getForEntity(url("/v3/api-docs"), String.class);
        assertEquals(HttpStatus.OK, docs.getStatusCode());
        assertNotNull(docs.getBody());
        assertTrue(docs.getBody().contains("/api/v1/accounts"));
        assertTrue(docs.getBody().contains("/api/v1/cards"));
        assertTrue(docs.getBody().contains("/api/v1/transactions"));
    }

    @Test
    @DisplayName("Accounts API E2E: create, get, deposit, and error handling")
    void testAccountsLifecycleAndErrors() {
        AccountResponse created = createAccount("cust-e2e-acct-1", BigDecimal.valueOf(250.00));
        assertEquals(0, BigDecimal.valueOf(250.00).compareTo(created.getBalance()));

        ResponseEntity<AccountResponse> fetched = restTemplate.getForEntity(
                url("/api/v1/accounts/" + created.getAccountId()), AccountResponse.class);
        assertEquals(HttpStatus.OK, fetched.getStatusCode());
        assertNotNull(fetched.getBody());
        assertEquals(created.getAccountId(), fetched.getBody().getAccountId());

        AccountDepositRequest depositReq = new AccountDepositRequest();
        depositReq.setAmount(BigDecimal.valueOf(150.00));
        ResponseEntity<AccountResponse> deposited = restTemplate.postForEntity(
                url("/api/v1/accounts/" + created.getAccountId() + "/deposit"), depositReq, AccountResponse.class);
        assertEquals(HttpStatus.OK, deposited.getStatusCode());
        assertNotNull(deposited.getBody());
        assertEquals(0, BigDecimal.valueOf(400.00).compareTo(deposited.getBody().getBalance()));

        ResponseEntity<ErrorResponse> notFound = restTemplate.getForEntity(
                url("/api/v1/accounts/missing-account-id"), ErrorResponse.class);
        assertEquals(HttpStatus.NOT_FOUND, notFound.getStatusCode());

        AccountCreateRequest invalidReq = new AccountCreateRequest();
        ResponseEntity<ErrorResponse> validationErr = restTemplate.postForEntity(
                url("/api/v1/accounts"), invalidReq, ErrorResponse.class);
        assertEquals(HttpStatus.BAD_REQUEST, validationErr.getStatusCode());
    }

    @Test
    @DisplayName("Cards API E2E: issue, bad CVV, activate, list, controls, freeze/unfreeze, lost status")
    void testCardsLifecycleAndControls() {
        AccountResponse acct = createAccount("cust-e2e-card-1", BigDecimal.valueOf(1000.00));

        CardIssuanceRequest issueReq = new CardIssuanceRequest();
        issueReq.setAccountId(acct.getAccountId());
        issueReq.setCardHolderName("Card E2E");
        issueReq.setDailyLimit(BigDecimal.valueOf(300.00));
        ResponseEntity<CardResponse> issueRes = restTemplate.postForEntity(url("/api/v1/cards/issue"), issueReq, CardResponse.class);
        assertEquals(HttpStatus.CREATED, issueRes.getStatusCode());
        CardResponse card = issueRes.getBody();
        assertNotNull(card);
        assertEquals(CardStatus.INACTIVE, card.getCardStatus());

        // Wrong CVV fails activation
        CardActivationRequest badAct = new CardActivationRequest();
        badAct.setCardId(card.getCardId());
        badAct.setCvv("000");
        badAct.setPin("4321");
        ResponseEntity<ErrorResponse> badActRes = restTemplate.postForEntity(
                url("/api/v1/cards/" + card.getCardId() + "/activate"), badAct, ErrorResponse.class);
        assertEquals(HttpStatus.BAD_REQUEST, badActRes.getStatusCode());

        // Valid activation succeeds
        CardActivationRequest goodAct = new CardActivationRequest();
        goodAct.setCardId(card.getCardId());
        goodAct.setCvv(card.getCvv());
        goodAct.setPin("4321");
        ResponseEntity<CardResponse> actRes = restTemplate.postForEntity(
                url("/api/v1/cards/" + card.getCardId() + "/activate"), goodAct, CardResponse.class);
        assertEquals(HttpStatus.OK, actRes.getStatusCode());

        // Get by ID and by account
        ResponseEntity<CardResponse> byId = restTemplate.getForEntity(url("/api/v1/cards/" + card.getCardId()), CardResponse.class);
        assertEquals(HttpStatus.OK, byId.getStatusCode());
        ResponseEntity<CardResponse[]> byAcct = restTemplate.getForEntity(
                url("/api/v1/cards/account/" + acct.getAccountId()), CardResponse[].class);
        assertEquals(HttpStatus.OK, byAcct.getStatusCode());
        assertNotNull(byAcct.getBody());
        assertTrue(byAcct.getBody().length >= 1);

        // Update controls (daily limit)
        CardControlsDto controls = new CardControlsDto();
        controls.setDailyLimit(BigDecimal.valueOf(750.00));
        ResponseEntity<CardResponse> ctrlRes = restTemplate.exchange(
                url("/api/v1/cards/" + card.getCardId() + "/controls"),
                HttpMethod.PUT, new HttpEntity<>(controls), CardResponse.class);
        assertEquals(HttpStatus.OK, ctrlRes.getStatusCode());
        assertNotNull(ctrlRes.getBody());
        assertEquals(0, BigDecimal.valueOf(750.00).compareTo(ctrlRes.getBody().getDailyLimit()));

        // Freeze & unfreeze
        assertEquals(CardStatus.FROZEN,
                restTemplate.postForEntity(url("/api/v1/cards/" + card.getCardId() + "/freeze"), null, CardResponse.class)
                        .getBody().getCardStatus());
        assertEquals(CardStatus.ACTIVE,
                restTemplate.postForEntity(url("/api/v1/cards/" + card.getCardId() + "/unfreeze"), null, CardResponse.class)
                        .getBody().getCardStatus());

        // Mark LOST_OR_STOLEN (terminal) and verify further status change is rejected
        CardStatusUpdateRequest lostReq = new CardStatusUpdateRequest();
        lostReq.setStatus(CardStatus.LOST_OR_STOLEN);
        ResponseEntity<CardResponse> lostRes = restTemplate.exchange(
                url("/api/v1/cards/" + card.getCardId() + "/status"),
                HttpMethod.PUT, new HttpEntity<>(lostReq), CardResponse.class);
        assertEquals(HttpStatus.OK, lostRes.getStatusCode());
        assertEquals(CardStatus.LOST_OR_STOLEN, lostRes.getBody().getCardStatus());

        CardStatusUpdateRequest reopenReq = new CardStatusUpdateRequest();
        reopenReq.setStatus(CardStatus.ACTIVE);
        ResponseEntity<ErrorResponse> reopenRes = restTemplate.exchange(
                url("/api/v1/cards/" + card.getCardId() + "/status"),
                HttpMethod.PUT, new HttpEntity<>(reopenReq), ErrorResponse.class);
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, reopenRes.getStatusCode());

        ResponseEntity<ErrorResponse> missingCard = restTemplate.getForEntity(url("/api/v1/cards/missing-card"), ErrorResponse.class);
        assertEquals(HttpStatus.NOT_FOUND, missingCard.getStatusCode());
    }

    @Test
    @DisplayName("Transactions API E2E: approve, decline paths, transaction lookup, card and account history")
    void testTransactionsAuthorizationAndLedgers() {
        AccountResponse acct = createAccount("cust-e2e-tx-1", BigDecimal.valueOf(500.00));
        CardResponse card = issueAndActivateCard(acct.getAccountId(), BigDecimal.valueOf(300.00), "5678");

        // 1. Approved purchase
        TransactionAuthorizationRequest okReq = new TransactionAuthorizationRequest();
        okReq.setCardNumber(card.getCardToken());
        okReq.setPin("5678");
        okReq.setAmount(BigDecimal.valueOf(100.00));
        okReq.setCurrency("USD");
        okReq.setMerchantName("Coffee Shop");
        okReq.setChannel(TransactionChannel.POS);
        ResponseEntity<TransactionAuthorizationResponse> okRes = restTemplate.postForEntity(
                url("/api/v1/transactions/authorize"), okReq, TransactionAuthorizationResponse.class);
        assertEquals(HttpStatus.OK, okRes.getStatusCode());
        assertNotNull(okRes.getBody());
        assertEquals(TransactionStatus.APPROVED, okRes.getBody().getStatus());
        String txId = okRes.getBody().getTransactionId();

        // 2. Wrong PIN decline
        TransactionAuthorizationRequest badPinReq = new TransactionAuthorizationRequest();
        badPinReq.setCardNumber(card.getCardToken());
        badPinReq.setPin("0000");
        badPinReq.setAmount(BigDecimal.valueOf(10.00));
        badPinReq.setCurrency("USD");
        ResponseEntity<TransactionAuthorizationResponse> badPinRes = restTemplate.postForEntity(
                url("/api/v1/transactions/authorize"), badPinReq, TransactionAuthorizationResponse.class);
        assertEquals(TransactionStatus.DECLINED, badPinRes.getBody().getStatus());
        assertEquals(DeclineReason.INVALID_PIN, badPinRes.getBody().getDeclineReason());

        // 3. Daily limit exceeded decline (remaining daily limit is 200.00)
        TransactionAuthorizationRequest overLimitReq = new TransactionAuthorizationRequest();
        overLimitReq.setCardNumber(card.getCardToken());
        overLimitReq.setPin("5678");
        overLimitReq.setAmount(BigDecimal.valueOf(250.00));
        overLimitReq.setCurrency("USD");
        ResponseEntity<TransactionAuthorizationResponse> overLimitRes = restTemplate.postForEntity(
                url("/api/v1/transactions/authorize"), overLimitReq, TransactionAuthorizationResponse.class);
        assertEquals(TransactionStatus.DECLINED, overLimitRes.getBody().getStatus());
        assertEquals(DeclineReason.EXCEEDS_DAILY_LIMIT, overLimitRes.getBody().getDeclineReason());

        // 4. Insufficient funds decline (raise daily limit above balance 400.00, then spend 450.00)
        CardControlsDto raiseLimit = new CardControlsDto();
        raiseLimit.setDailyLimit(BigDecimal.valueOf(1000.00));
        restTemplate.put(url("/api/v1/cards/" + card.getCardId() + "/controls"), raiseLimit);

        TransactionAuthorizationRequest noFundsReq = new TransactionAuthorizationRequest();
        noFundsReq.setCardNumber(card.getCardToken());
        noFundsReq.setPin("5678");
        noFundsReq.setAmount(BigDecimal.valueOf(450.00));
        noFundsReq.setCurrency("USD");
        ResponseEntity<TransactionAuthorizationResponse> noFundsRes = restTemplate.postForEntity(
                url("/api/v1/transactions/authorize"), noFundsReq, TransactionAuthorizationResponse.class);
        assertEquals(TransactionStatus.DECLINED, noFundsRes.getBody().getStatus());
        assertEquals(DeclineReason.INSUFFICIENT_FUNDS, noFundsRes.getBody().getDeclineReason());

        // 5. Lookup by transactionId, cardId, and accountId
        ResponseEntity<TransactionResponse> txById = restTemplate.getForEntity(
                url("/api/v1/transactions/" + txId), TransactionResponse.class);
        assertEquals(HttpStatus.OK, txById.getStatusCode());
        assertEquals(txId, txById.getBody().getTransactionId());

        ResponseEntity<TransactionResponse[]> cardTxs = restTemplate.getForEntity(
                url("/api/v1/transactions/card/" + card.getCardId()), TransactionResponse[].class);
        assertEquals(HttpStatus.OK, cardTxs.getStatusCode());
        assertTrue(cardTxs.getBody().length >= 4);

        ResponseEntity<TransactionResponse[]> acctTxs = restTemplate.getForEntity(
                url("/api/v1/transactions/account/" + acct.getAccountId()), TransactionResponse[].class);
        assertEquals(HttpStatus.OK, acctTxs.getStatusCode());
        assertTrue(acctTxs.getBody().length >= 4);

        ResponseEntity<ErrorResponse> missingTx = restTemplate.getForEntity(
                url("/api/v1/transactions/missing-tx"), ErrorResponse.class);
        assertEquals(HttpStatus.NOT_FOUND, missingTx.getStatusCode());
    }
}
