# Business logic

## Rules

| ID | Endpoint | Rule | Limit | Expected |
|---|---|---|---|---|
| R1 | POST /api/v1/accounts | A customer with an id and a name can open an account; the initial deposit is its balance | 500.00 | balance 500.00, status ACTIVE |
| R2 | POST /api/v1/accounts/{accountId}/deposit | A deposit is added to the balance and the available balance | 500.00 + 100.00 | balance 600.00 |
| R3 | POST /api/v1/cards/issue | A new card is a VISA debit card, inactive, with a masked number and a daily limit of 1000.00 | 1000.00 | status INACTIVE |
| R4 | POST /api/v1/cards/{cardId}/activate | Activation needs the card's CVV and sets a 4-digit PIN | | status ACTIVE |
| R5 | POST /api/v1/transactions/authorize | An approved payment reduces the account balance by the amount | 500.00 - 25.00 | balance 475.00, status APPROVED |
| R6 | POST /api/v1/transactions/authorize | A payment on a card that is not activated is declined | | status DECLINED, declineReason CARD_INACTIVE |
| R7 | POST /api/v1/transactions/authorize | A payment on a frozen card is declined | | status DECLINED, declineReason CARD_FROZEN |
| R8 | POST /api/v1/transactions/authorize | A wrong PIN is declined; the third wrong PIN in a row blocks the card | 3 | declineReason INVALID_PIN |
| R9 | POST /api/v1/transactions/authorize | A payment that would take the day's spending over the daily limit is declined; reaching the limit exactly is allowed | 1000.00 | declineReason EXCEEDS_DAILY_LIMIT |
| R10 | POST /api/v1/transactions/authorize | A payment larger than the account balance is declined | | declineReason INSUFFICIENT_FUNDS |
| R11 | GET /api/v1/transactions/card/{cardId} | A card's history lists its approved and declined payments with the masked card number | | |
