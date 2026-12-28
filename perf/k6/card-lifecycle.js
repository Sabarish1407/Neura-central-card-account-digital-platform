import http from 'k6/http';
import { check } from 'k6';

const BASE_URL = __ENV.BASE_URL || 'http://127.0.0.1:8080';
const JSON_HEADERS = { 'Content-Type': 'application/json' };

function params(endpoint) {
  return { headers: JSON_HEADERS, tags: { endpoint } };
}

export default function () {
  const uid = `${__VU}-${__ITER}-${Date.now()}`;

  // 1. Create account
  const createAcctRes = http.post(
    `${BASE_URL}/api/v1/accounts`,
    JSON.stringify({
      customerId: `perf-cust-${uid}`,
      customerName: `Perf User ${uid}`,
      accountType: 'CHECKING',
      initialDeposit: 1000.00,
      currency: 'USD',
    }),
    params('POST /api/v1/accounts')
  );
  if (!check(createAcctRes, { 'create account 201': (r) => r.status === 201 })) return;
  const accountId = createAcctRes.json('accountId');
  if (!accountId) return;

  // 2. Get account & 3. Deposit
  http.get(`${BASE_URL}/api/v1/accounts/${accountId}`, params('GET /api/v1/accounts/:accountId'));
  http.post(
    `${BASE_URL}/api/v1/accounts/${accountId}/deposit`,
    JSON.stringify({ amount: 250.00, description: 'Perf deposit' }),
    params('POST /api/v1/accounts/:accountId/deposit')
  );

  // 4. Issue card
  const issueRes = http.post(
    `${BASE_URL}/api/v1/cards/issue`,
    JSON.stringify({
      accountId,
      cardHolderName: `Perf Holder ${uid}`,
      cardType: 'DEBIT',
      cardNetwork: 'VISA',
      currency: 'USD',
      dailyLimit: 500.00,
    }),
    params('POST /api/v1/cards/issue')
  );
  if (!check(issueRes, { 'issue card 201': (r) => r.status === 201 })) return;
  const cardId = issueRes.json('cardId');
  const cvv = issueRes.json('cvv');
  const cardToken = issueRes.json('cardToken');
  if (!cardId || !cvv || !cardToken) return;

  // 5. Activate card
  const actRes = http.post(
    `${BASE_URL}/api/v1/cards/${cardId}/activate`,
    JSON.stringify({ cardId, cvv, pin: '4321' }),
    params('POST /api/v1/cards/:cardId/activate')
  );
  if (!check(actRes, { 'activate card 200': (r) => r.status === 200 })) return;

  // 6. Get card by ID & 7. Get cards by account
  http.get(`${BASE_URL}/api/v1/cards/${cardId}`, params('GET /api/v1/cards/:cardId'));
  http.get(`${BASE_URL}/api/v1/cards/account/${accountId}`, params('GET /api/v1/cards/account/:accountId'));

  // 8. Update card controls
  http.put(
    `${BASE_URL}/api/v1/cards/${cardId}/controls`,
    JSON.stringify({ dailyLimit: 800.00 }),
    params('PUT /api/v1/cards/:cardId/controls')
  );

  // 9. Freeze & 10. Unfreeze card
  http.post(`${BASE_URL}/api/v1/cards/${cardId}/freeze`, null, params('POST /api/v1/cards/:cardId/freeze'));
  http.post(`${BASE_URL}/api/v1/cards/${cardId}/unfreeze`, null, params('POST /api/v1/cards/:cardId/unfreeze'));

  // 11. Authorize transaction
  const authRes = http.post(
    `${BASE_URL}/api/v1/transactions/authorize`,
    JSON.stringify({
      cardNumber: cardToken,
      pin: '4321',
      amount: 50.00,
      currency: 'USD',
      transactionType: 'PURCHASE',
      channel: 'POS',
      merchantName: 'Perf Merchant',
    }),
    params('POST /api/v1/transactions/authorize')
  );
  const txId = authRes.json('transactionId');

  // 12. Get transaction by ID, 13. by card, 14. by account
  if (txId) {
    http.get(`${BASE_URL}/api/v1/transactions/${txId}`, params('GET /api/v1/transactions/:transactionId'));
  }
  http.get(`${BASE_URL}/api/v1/transactions/card/${cardId}`, params('GET /api/v1/transactions/card/:cardId'));
  http.get(`${BASE_URL}/api/v1/transactions/account/${accountId}`, params('GET /api/v1/transactions/account/:accountId'));

  // 15. Update card status
  http.put(
    `${BASE_URL}/api/v1/cards/${cardId}/status`,
    JSON.stringify({ status: 'LOST_OR_STOLEN' }),
    params('PUT /api/v1/cards/:cardId/status')
  );
}
