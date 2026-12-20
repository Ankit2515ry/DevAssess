/**
 * Express calls this function for every request to /prices.
 * next() lets the request pass. res.status(...).json(...) answers it here.
 */
export function rateLimit(store) {
  return async (req, res, next) => {
    // TODO: at most 5 requests in 3 seconds for each customer
    next();
  };
}
