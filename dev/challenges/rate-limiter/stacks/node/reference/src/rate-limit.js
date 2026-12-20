const LIMIT = 5;
const WINDOW_MS = 3000;

/** At most 5 requests in 3 seconds for each customer. */
export function rateLimit(store) {
  return async (req, res, next) => {
    // Reading and then writing would be two steps, and parallel requests would read the same number
    const { value, millisecondsLeft } = await store.increment(`limit:${req.get('X-Customer')}`, WINDOW_MS);
    if (value <= LIMIT) {
      next();
      return;
    }
    res
      .status(429)
      .set('Retry-After', String(Math.max(1, Math.ceil(millisecondsLeft / 1000))))
      .json({ error: 'Too many requests' });
  };
}
