import assert from 'node:assert/strict';
import { after, before, test } from 'node:test';
import { createApp } from '../../src/app.js';

let server;
let address;

before(async () => {
  server = createApp().listen(0); // any free port
  await new Promise((resolve) => server.once('listening', resolve));
  address = `http://localhost:${server.address().port}`;
});

after(() => server.close());

const price = (customer) => fetch(`${address}/prices/tea`, { headers: { 'X-Customer': customer } });

test('answers a request within the limit', async () => {
  const response = await price('asha');

  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { product: 'tea', price: 120 });
});

test('refuses the sixth request', async () => {
  const codes = [];
  for (let i = 0; i < 6; i++) {
    codes.push((await price('ravi')).status);
  }

  assert.deepEqual(codes, [200, 200, 200, 200, 200, 429]);
});
