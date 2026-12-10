# Error codes

## Defaults

| Kind | Status |
|---|---|
| validation | 400 |
| notFound | 404 |

## Errors

| Endpoint | Case | Status | Code | Message |
|---|---|---|---|---|
| GET /api/v1/accounts/{accountId} | the account does not exist | 404 | | Account not found |
| GET /api/v1/cards/{cardId} | the card does not exist | 404 | | Card not found |
| POST /api/v1/cards/{cardId}/activate | the CVV is wrong | 400 | | Invalid CVV |
| POST /api/v1/cards/{cardId}/activate | the card was already activated | 409 | | already active |
