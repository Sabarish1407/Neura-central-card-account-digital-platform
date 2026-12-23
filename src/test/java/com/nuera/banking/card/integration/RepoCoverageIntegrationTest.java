package com.nuera.banking.card.integration;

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

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@DisplayName("Repo Coverage Integration Tests: Remaining Endpoints & Error Flows")
class RepoCoverageIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    @Test
    @DisplayName("Integration coverage for deposits, controls, terminal status, lookups, and errors")
    void testRemainingIntegrationPaths() {
        AccountCreateRequest acctReq = new AccountCreateRequest();
        acctReq.setCustomerId("int-cov-1");
        acctReq.setCustomerName("Int User");
        acctReq.setAccountType(AccountType.SAVINGS);
        acctReq.setInitialDeposit(BigDecimal.valueOf(300));
        acctReq.setCurrency("USD");
        AccountResponse acct = restTemplate.postForEntity(url("/api/v1/accounts"), acctReq, AccountResponse.class).getBody();
        assertNotNull(acct);

        ResponseEntity<AccountResponse> dep = restTemplate.postForEntity(
                url("/api/v1/accounts/" + acct.getAccountId() + "/deposit"),
                new AccountDepositRequest(BigDecimal.valueOf(200), "USD"), AccountResponse.class);
        assertEquals(HttpStatus.OK, dep.getStatusCode());

        CardIssuanceRequest issueReq = new CardIssuanceRequest();
        issueReq.setAccountId(acct.getAccountId());
        issueReq.setCardHolderName("Int User");
        issueReq.setDailyLimit(BigDecimal.valueOf(250));
        CardResponse card = restTemplate.postForEntity(url("/api/v1/cards/issue"), issueReq, CardResponse.class).getBody();
        assertNotNull(card);

        CardActivationRequest actReq = new CardActivationRequest();
        actReq.setCardId(card.getCardId());
        actReq.setCvv(card.getCvv());
        actReq.setPin("3456");
        restTemplate.postForEntity(url("/api/v1/cards/" + card.getCardId() + "/activate"), actReq, CardResponse.class);

        restTemplate.put(url("/api/v1/cards/" + card.getCardId() + "/controls"), new CardControlsDto(BigDecimal.valueOf(500)));
        assertEquals(HttpStatus.OK, restTemplate.getForEntity(url("/api/v1/cards/" + card.getCardId()), CardResponse.class).getStatusCode());
        assertEquals(HttpStatus.OK, restTemplate.getForEntity(url("/api/v1/cards/account/" + acct.getAccountId()), CardResponse[].class).getStatusCode());

        TransactionAuthorizationRequest txReq = new TransactionAuthorizationRequest();
        txReq.setCardNumber(card.getCardToken());
        txReq.setPin("3456");
        txReq.setAmount(BigDecimal.valueOf(50));
        txReq.setCurrency("USD");
        txReq.setMerchantName("Int Merchant");
        txReq.setChannel(TransactionChannel.ATM);
        TransactionAuthorizationResponse txRes = restTemplate.postForEntity(
                url("/api/v1/transactions/authorize"), txReq, TransactionAuthorizationResponse.class).getBody();
        assertNotNull(txRes);

        assertEquals(HttpStatus.OK, restTemplate.getForEntity(url("/api/v1/transactions/" + txRes.getTransactionId()), TransactionResponse.class).getStatusCode());
        assertEquals(HttpStatus.OK, restTemplate.getForEntity(url("/api/v1/transactions/account/" + acct.getAccountId()), TransactionResponse[].class).getStatusCode());

        ResponseEntity<ErrorResponse> nf = restTemplate.getForEntity(url("/api/v1/transactions/missing-tx"), ErrorResponse.class);
        assertEquals(HttpStatus.NOT_FOUND, nf.getStatusCode());
        ResponseEntity<ErrorResponse> bad = restTemplate.postForEntity(url("/api/v1/accounts"), new AccountCreateRequest(), ErrorResponse.class);
        assertEquals(HttpStatus.BAD_REQUEST, bad.getStatusCode());

        restTemplate.put(url("/api/v1/cards/" + card.getCardId() + "/status"), new CardStatusUpdateRequest(CardStatus.LOST_OR_STOLEN, "lost"));
        ResponseEntity<ErrorResponse> unproc = restTemplate.exchange(
                url("/api/v1/cards/" + card.getCardId() + "/status"), HttpMethod.PUT,
                new HttpEntity<>(new CardStatusUpdateRequest(CardStatus.ACTIVE, "reopen")), ErrorResponse.class);
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, unproc.getStatusCode());
    }
}
