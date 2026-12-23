package com.nuera.banking.card.contract;

import com.nuera.banking.card.model.dto.*;
import com.nuera.banking.card.model.enums.*;
import org.junit.jupiter.api.DisplayName;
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
@DisplayName("E2E OpenAPI Contract Tests")
class RepoContractTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    @Test
    @DisplayName("OpenAPI spec exposes all expected paths and schemas")
    void testOpenApiContractPaths() {
        ResponseEntity<Map> docs = restTemplate.getForEntity(url("/v3/api-docs"), Map.class);
        assertEquals(HttpStatus.OK, docs.getStatusCode());
        assertNotNull(docs.getBody());
        Map<?, ?> paths = (Map<?, ?>) docs.getBody().get("paths");
        assertNotNull(paths);
        assertTrue(paths.containsKey("/api/v1/accounts"));
        assertTrue(paths.containsKey("/api/v1/accounts/{accountId}"));
        assertTrue(paths.containsKey("/api/v1/accounts/{accountId}/deposit"));
        assertTrue(paths.containsKey("/api/v1/cards/issue"));
        assertTrue(paths.containsKey("/api/v1/cards/{cardId}/activate"));
        assertTrue(paths.containsKey("/api/v1/cards/{cardId}"));
        assertTrue(paths.containsKey("/api/v1/cards/account/{accountId}"));
        assertTrue(paths.containsKey("/api/v1/cards/{cardId}/freeze"));
        assertTrue(paths.containsKey("/api/v1/cards/{cardId}/unfreeze"));
        assertTrue(paths.containsKey("/api/v1/cards/{cardId}/status"));
        assertTrue(paths.containsKey("/api/v1/cards/{cardId}/controls"));
        assertTrue(paths.containsKey("/api/v1/transactions/authorize"));
        assertTrue(paths.containsKey("/api/v1/transactions/{transactionId}"));
        assertTrue(paths.containsKey("/api/v1/transactions/card/{cardId}"));
        assertTrue(paths.containsKey("/api/v1/transactions/account/{accountId}"));
    }

    @Test
    @DisplayName("E2E Contract verification for all request/response & error payloads")
    void testE2EApiContracts() {
        AccountCreateRequest acctReq = new AccountCreateRequest();
        acctReq.setCustomerId("contract-cust-1");
        acctReq.setCustomerName("Contract User");
        acctReq.setAccountType(AccountType.CHECKING);
        acctReq.setInitialDeposit(BigDecimal.valueOf(500.00));
        acctReq.setCurrency("USD");
        ResponseEntity<AccountResponse> acctRes = restTemplate.postForEntity(url("/api/v1/accounts"), acctReq, AccountResponse.class);
        assertEquals(HttpStatus.CREATED, acctRes.getStatusCode());
        AccountResponse acct = acctRes.getBody();
        assertNotNull(acct);
        assertNotNull(acct.getAccountId());
        assertEquals(AccountStatus.ACTIVE, acct.getStatus());

        assertEquals(HttpStatus.OK,
                restTemplate.getForEntity(url("/api/v1/accounts/" + acct.getAccountId()), AccountResponse.class).getStatusCode());
        assertEquals(HttpStatus.OK,
                restTemplate.postForEntity(url("/api/v1/accounts/" + acct.getAccountId() + "/deposit"),
                        new AccountDepositRequest(BigDecimal.valueOf(100), "USD"), AccountResponse.class).getStatusCode());

        CardIssuanceRequest issueReq = new CardIssuanceRequest();
        issueReq.setAccountId(acct.getAccountId());
        issueReq.setCardHolderName("Contract User");
        issueReq.setDailyLimit(BigDecimal.valueOf(300.00));
        ResponseEntity<CardResponse> cardRes = restTemplate.postForEntity(url("/api/v1/cards/issue"), issueReq, CardResponse.class);
        assertEquals(HttpStatus.CREATED, cardRes.getStatusCode());
        CardResponse card = cardRes.getBody();
        assertNotNull(card);
        assertNotNull(card.getCardToken());
        assertNotNull(card.getCvv());

        CardActivationRequest actReq = new CardActivationRequest();
        actReq.setCardId(card.getCardId());
        actReq.setCvv(card.getCvv());
        actReq.setPin("1122");
        assertEquals(HttpStatus.OK,
                restTemplate.postForEntity(url("/api/v1/cards/" + card.getCardId() + "/activate"), actReq, CardResponse.class)
                        .getStatusCode());

        assertEquals(HttpStatus.OK, restTemplate.getForEntity(url("/api/v1/cards/" + card.getCardId()), CardResponse.class).getStatusCode());
        assertEquals(HttpStatus.OK, restTemplate.getForEntity(url("/api/v1/cards/account/" + acct.getAccountId()), CardResponse[].class).getStatusCode());
        assertEquals(HttpStatus.OK,
                restTemplate.exchange(url("/api/v1/cards/" + card.getCardId() + "/controls"), HttpMethod.PUT,
                        new HttpEntity<>(new CardControlsDto(BigDecimal.valueOf(400))), CardResponse.class).getStatusCode());
        assertEquals(HttpStatus.OK, restTemplate.postForEntity(url("/api/v1/cards/" + card.getCardId() + "/freeze"), null, CardResponse.class).getStatusCode());
        assertEquals(HttpStatus.OK, restTemplate.postForEntity(url("/api/v1/cards/" + card.getCardId() + "/unfreeze"), null, CardResponse.class).getStatusCode());

        TransactionAuthorizationRequest txReq = new TransactionAuthorizationRequest();
        txReq.setCardNumber(card.getCardToken());
        txReq.setPin("1122");
        txReq.setAmount(BigDecimal.valueOf(75.00));
        txReq.setCurrency("USD");
        txReq.setMerchantName("Contract Merchant");
        txReq.setChannel(TransactionChannel.POS);
        ResponseEntity<TransactionAuthorizationResponse> txRes = restTemplate.postForEntity(
                url("/api/v1/transactions/authorize"), txReq, TransactionAuthorizationResponse.class);
        assertEquals(HttpStatus.OK, txRes.getStatusCode());
        assertNotNull(txRes.getBody());
        assertEquals(TransactionStatus.APPROVED, txRes.getBody().getStatus());
        String txId = txRes.getBody().getTransactionId();

        assertEquals(HttpStatus.OK, restTemplate.getForEntity(url("/api/v1/transactions/" + txId), TransactionResponse.class).getStatusCode());
        assertEquals(HttpStatus.OK, restTemplate.getForEntity(url("/api/v1/transactions/card/" + card.getCardId()), TransactionResponse[].class).getStatusCode());
        assertEquals(HttpStatus.OK, restTemplate.getForEntity(url("/api/v1/transactions/account/" + acct.getAccountId()), TransactionResponse[].class).getStatusCode());

        // Error contract checks (404, 400, 422)
        ResponseEntity<ErrorResponse> nf = restTemplate.getForEntity(url("/api/v1/accounts/missing"), ErrorResponse.class);
        assertEquals(HttpStatus.NOT_FOUND, nf.getStatusCode());
        assertEquals(404, nf.getBody().getStatus());

        ResponseEntity<ErrorResponse> bad = restTemplate.postForEntity(url("/api/v1/accounts"), new AccountCreateRequest(), ErrorResponse.class);
        assertEquals(HttpStatus.BAD_REQUEST, bad.getStatusCode());
        assertEquals(400, bad.getBody().getStatus());

        CardStatusUpdateRequest lostReq = new CardStatusUpdateRequest(CardStatus.LOST_OR_STOLEN, "lost");
        restTemplate.put(url("/api/v1/cards/" + card.getCardId() + "/status"), lostReq);
        ResponseEntity<ErrorResponse> unproc = restTemplate.exchange(
                url("/api/v1/cards/" + card.getCardId() + "/status"), HttpMethod.PUT,
                new HttpEntity<>(new CardStatusUpdateRequest(CardStatus.ACTIVE, "reopen")), ErrorResponse.class);
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, unproc.getStatusCode());
        assertEquals(422, unproc.getBody().getStatus());

        // Additional contract decline & bad-CVV checks
        CardActivationRequest badAct = new CardActivationRequest();
        badAct.setCardId(card.getCardId());
        badAct.setCvv("000");
        badAct.setPin("1122");
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,
                restTemplate.postForEntity(url("/api/v1/cards/" + card.getCardId() + "/activate"), badAct, ErrorResponse.class)
                        .getStatusCode());

        TransactionAuthorizationRequest badPinReq = new TransactionAuthorizationRequest();
        badPinReq.setCardNumber(card.getCardToken());
        badPinReq.setPin("0000");
        badPinReq.setAmount(BigDecimal.valueOf(10));
        badPinReq.setCurrency("USD");
        ResponseEntity<TransactionAuthorizationResponse> badPinRes = restTemplate.postForEntity(
                url("/api/v1/transactions/authorize"), badPinReq, TransactionAuthorizationResponse.class);
        assertEquals(TransactionStatus.DECLINED, badPinRes.getBody().getStatus());
    }
}
