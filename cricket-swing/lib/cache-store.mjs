// Pairing mailbox on Vercel's Runtime Cache. Entries expire by themselves, so there is nothing to sweep.
export const cacheStore = cache => ({
  setJSON: (k, v) => cache.set(k, v, { ttl: 600 }),
  get: k => cache.get(k),
  delete: k => cache.delete(k),
  list: async () => ({ blobs: [], directories: [] }),
});
