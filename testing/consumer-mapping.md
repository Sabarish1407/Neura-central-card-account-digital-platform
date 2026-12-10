# Consumer mapping: card service

Which fields each client reads. Removing or renaming one of these breaks that client.

## Consumers

| Consumer | Endpoint | Fields |
|---|---|---|
| web-app | POST /api/v1/accounts | accountId, accountNumber, balance, status |
| web-app | POST /api/v1/cards/issue | cardId, cardToken, maskedCardNumber, cardStatus |
| web-app | GET /api/v1/cards/{cardId} | cardStatus, dailyLimit |
| pos-terminal | POST /api/v1/transactions/authorize | status, transactionId |
| mobile-app | GET /api/v1/transactions/card/{cardId} | transactionId, amount, status |
