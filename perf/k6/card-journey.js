// A cardholder's day: open an account, get a card, activate it, pay once, read the card and its transactions.
import http from 'k6/http';
import { check } from 'k6';

const BASE = __ENV.BASE_URL || 'http://localhost:8081';

function params(endpoint) {
  return { headers: { 'Content-Type': 'application/json' }, tags: { endpoint } };
}

export default function () {
  const id = `perf-${__VU}-${__ITER}-${Date.now() % 100000}`;
  const account = http.post(`${BASE}/api/v1/accounts`, JSON.stringify({ customerId: id, customerName: 'Perf User', initialDeposit: 500 }),
    params('POST /api/v1/accounts'));
  check(account, { 'account opened': (r) => r.status === 201 || r.status === 200 });
  if (account.status >= 300) {
    return;
  }
  const accountId = account.json('accountId');
  const card = http.post(`${BASE}/api/v1/cards/issue`, JSON.stringify({ accountId, cardHolderName: 'Perf User' }),
    params('POST /api/v1/cards/issue'));
  check(card, { 'card issued': (r) => r.status < 300 });
  if (card.status >= 300) {
    return;
  }
  const cardId = card.json('cardId');
  check(http.post(`${BASE}/api/v1/cards/${cardId}/activate`, JSON.stringify({ cvv: card.json('cvv'), pin: '1234' }),
    params('POST /api/v1/cards/:cardId/activate')), { 'card activated': (r) => r.status < 300 });
  check(http.post(`${BASE}/api/v1/transactions/authorize`, JSON.stringify({ cardNumber: card.json('cardToken'), pin: '1234', amount: 25 }),
    params('POST /api/v1/transactions/authorize')), { 'payment authorised': (r) => r.status < 300 });
  check(http.get(`${BASE}/api/v1/cards/${cardId}`, params('GET /api/v1/cards/:cardId')), { 'card read': (r) => r.status === 200 });
  check(http.get(`${BASE}/api/v1/transactions/card/${cardId}`, params('GET /api/v1/transactions/card/:cardId')),
    { 'history read': (r) => r.status === 200 });
}
