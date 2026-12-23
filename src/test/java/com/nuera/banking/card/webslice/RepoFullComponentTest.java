package com.nuera.banking.card.webslice;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nuera.banking.card.model.dto.*;
import com.nuera.banking.card.model.enums.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Full Component Tests: MockMvc -> Controllers -> Services -> Repositories")
class RepoFullComponentTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("Component flow across Accounts, Cards, Transactions, and ErrorHandler")
    void testFullComponentFlow() throws Exception {
        AccountCreateRequest acctReq = new AccountCreateRequest();
        acctReq.setCustomerId("comp-cust-1");
        acctReq.setCustomerName("Component User");
        acctReq.setAccountType(AccountType.CHECKING);
        acctReq.setInitialDeposit(BigDecimal.valueOf(600));
        acctReq.setCurrency("USD");

        String acctJson = mockMvc.perform(post("/api/v1/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(acctReq)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        AccountResponse acct = objectMapper.readValue(acctJson, AccountResponse.class);

        mockMvc.perform(get("/api/v1/accounts/" + acct.getAccountId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(acct.getAccountId()));

        AccountDepositRequest depReq = new AccountDepositRequest(BigDecimal.valueOf(100), "USD");
        mockMvc.perform(post("/api/v1/accounts/" + acct.getAccountId() + "/deposit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(depReq)))
                .andExpect(status().isOk());

        CardIssuanceRequest issueReq = new CardIssuanceRequest();
        issueReq.setAccountId(acct.getAccountId());
        issueReq.setCardHolderName("Component User");
        issueReq.setDailyLimit(BigDecimal.valueOf(300));
        String cardJson = mockMvc.perform(post("/api/v1/cards/issue")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(issueReq)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        CardResponse card = objectMapper.readValue(cardJson, CardResponse.class);

        CardActivationRequest actReq = new CardActivationRequest();
        actReq.setCardId(card.getCardId());
        actReq.setCvv(card.getCvv());
        actReq.setPin("2468");
        mockMvc.perform(post("/api/v1/cards/" + card.getCardId() + "/activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(actReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cardStatus").value("ACTIVE"));

        mockMvc.perform(get("/api/v1/cards/" + card.getCardId())).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/cards/account/" + acct.getAccountId())).andExpect(status().isOk());

        CardControlsDto ctrl = new CardControlsDto(BigDecimal.valueOf(400));
        mockMvc.perform(put("/api/v1/cards/" + card.getCardId() + "/controls")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(ctrl)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/cards/" + card.getCardId() + "/freeze")).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/cards/" + card.getCardId() + "/unfreeze")).andExpect(status().isOk());

        TransactionAuthorizationRequest txReq = new TransactionAuthorizationRequest();
        txReq.setCardNumber(card.getCardToken());
        txReq.setPin("2468");
        txReq.setAmount(BigDecimal.valueOf(150));
        txReq.setCurrency("USD");
        txReq.setMerchantName("Bookstore");
        txReq.setChannel(TransactionChannel.POS);

        String txJson = mockMvc.perform(post("/api/v1/transactions/authorize")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(txReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andReturn().getResponse().getContentAsString();
        TransactionAuthorizationResponse txRes = objectMapper.readValue(txJson, TransactionAuthorizationResponse.class);

        mockMvc.perform(get("/api/v1/transactions/" + txRes.getTransactionId())).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/transactions/card/" + card.getCardId())).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/transactions/account/" + acct.getAccountId())).andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/accounts/missing")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/accounts").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        // Wrong PIN decline and terminal LOST_OR_STOLEN transition
        txReq.setPin("0000");
        mockMvc.perform(post("/api/v1/transactions/authorize")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(txReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"))
                .andExpect(jsonPath("$.declineReason").value("INVALID_PIN"));

        txReq.setPin("2468");
        txReq.setAmount(BigDecimal.valueOf(5000));
        mockMvc.perform(post("/api/v1/transactions/authorize")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(txReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"));

        CardStatusUpdateRequest lostReq = new CardStatusUpdateRequest(CardStatus.LOST_OR_STOLEN, "lost");
        mockMvc.perform(put("/api/v1/cards/" + card.getCardId() + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(lostReq)))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/v1/cards/" + card.getCardId() + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CardStatusUpdateRequest(CardStatus.ACTIVE, "reopen"))))
                .andExpect(status().isUnprocessableEntity());
    }
}
