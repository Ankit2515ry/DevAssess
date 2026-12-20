import express from 'express';
import { rateLimit } from './rate-limit.js';
import { Store } from './store.js';

const PRICES = { tea: 120, coffee: 310, sugar: 45 };

export function createApp(store = new Store()) {
  const app = express();

  app.get('/health', (req, res) => {
    res.json({ status: 'UP' });
  });

  app.use('/prices', (req, res, next) => {
    if (!req.get('X-Customer')) {
      res.status(400).json({ error: 'The header X-Customer is required' });
      return;
    }
    next();
  });

  app.use('/prices', rateLimit(store));

  app.get('/prices/:product', (req, res) => {
    const price = PRICES[req.params.product];
    if (price === undefined) {
      res.status(404).json({ error: 'There is no such product' });
      return;
    }
    res.json({ product: req.params.product, price });
  });

  return app;
}
