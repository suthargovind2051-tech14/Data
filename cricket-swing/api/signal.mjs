// Vercel's version of netlify/functions/signal.mts
import { getCache } from '@vercel/functions';
import { handle } from '../lib/signal-core.mjs';
import { cacheStore } from '../lib/cache-store.mjs';

export default { fetch: req => handle(req, cacheStore(getCache({ namespace: 'cricket-pairing' }))) };
