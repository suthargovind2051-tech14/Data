// Firebase Cloud Messaging, HTTP v1: high priority and data only, so the app draws every notification.
import type { Push, PushResult } from './core.ts';
import { b64url } from './core.ts';

export const noPush: Push = { ready: false, send: async () => 'ok' };

export function fcm(serviceAccountJson: string, http: typeof fetch = fetch): Push {
  const sa = JSON.parse(serviceAccountJson) as { client_email: string; private_key: string; project_id: string; token_uri?: string };
  const tokenUri = sa.token_uri ?? 'https://oauth2.googleapis.com/token';
  let token = '', until = 0;

  async function accessToken(): Promise<string> {
    if (token && Date.now() < until) return token;
    const enc = (o: unknown) => b64url(new TextEncoder().encode(JSON.stringify(o)));
    const iat = Math.floor(Date.now() / 1000);
    const text = `${enc({ alg: 'RS256', typ: 'JWT' })}.${enc({
      iss: sa.client_email, scope: 'https://www.googleapis.com/auth/firebase.messaging', aud: tokenUri, iat, exp: iat + 3600,
    })}`;
    const der = Uint8Array.from(atob(sa.private_key.replace(/-----[^-]+-----|\s/g, '')), (c) => c.charCodeAt(0));
    const key = await crypto.subtle.importKey('pkcs8', der, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['sign']);
    const sig = new Uint8Array(await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, new TextEncoder().encode(text)));
    const r = await http(tokenUri, {
      method: 'POST',
      headers: { 'content-type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion: `${text}.${b64url(sig)}` }),
    });
    if (!r.ok) throw new Error(`google sign-in ${r.status}`);
    const j = (await r.json()) as { access_token: string; expires_in: number };
    token = j.access_token;
    until = Date.now() + (j.expires_in - 300) * 1000;
    return token;
  }

  return {
    ready: true,
    async send(device, data, ttlSeconds): Promise<PushResult> {
      const r = await http(`https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`, {
        method: 'POST',
        headers: { authorization: `Bearer ${await accessToken()}`, 'content-type': 'application/json' },
        body: JSON.stringify({ message: { token: device, data, android: { priority: 'HIGH', ttl: `${ttlSeconds}s` } } }),
      });
      if (r.ok) return 'ok';
      const body = await r.text();
      if (r.status === 404 || body.includes('UNREGISTERED') || body.includes('SENDER_ID_MISMATCH')) return 'gone';
      if (r.status === 400) return body.includes('registration token') ? 'gone' : 'ok'; // retrying can't fix a bad message
      if (r.status === 401) until = 0;
      return 'retry';
    },
  };
}
