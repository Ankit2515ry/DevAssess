# API-31: Limit requests per customer

One customer called our price API thousands of times per second, and it became slow for everybody. We want a limit for each customer.

## What we need

A customer may send **5 requests in 3 seconds** to `/prices/...`. The header `X-Customer` names the customer.

- The window starts with the first request of a customer. After 3 seconds, the counting starts again.
- Above the limit: answer `429 Too Many Requests`. The header `Retry-After` tells in whole seconds when the customer can try again (1, 2 or 3).
- Customers don't share their limits.
- The limit must also hold when many requests arrive at the same moment.
- `GET /health` has no limit.

## Good to know

- Write the limit in `src/rate-limit.js`. `src/app.js` already uses it.
- Count in the shared store, `src/store.js`. Later, several servers will use the same store, so a variable in your own file is not enough. You can't change this file. Read it first: reading and writing take a moment, like in a real database.
- Run the visible tests with the button in the tab **Tests**, or with `npm test`. Some of them fail until you solve the ticket.
- To try the API in a terminal: `npm start`. Use a second terminal for requests: `node -e "fetch('http://localhost:8080/prices/tea', {headers: {'X-Customer': 'asha'}}).then(r => console.log(r.status))"`
- There is no internet in this workspace. Express is already installed.
