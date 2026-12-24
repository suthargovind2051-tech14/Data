// Every decision from section 4 of the specification, in one place.
const env = (globalThis as any).process?.env ?? {};
const num = (k: string, d: number) => (env[k] ? Number(env[k]) : d);

export const APP_NAME: string = env.APP_NAME || 'CricFy';

export const config = {
  QUIET_HOURS_ENABLED: env.QUIET_HOURS_ENABLED !== 'false',
  QUIET_START_HOUR: 23,
  QUIET_END_HOUR: 8,
  MIN_AGE: num('MIN_AGE', 18),
  VOTE_CUTOFF_MINUTES: num('VOTE_CUTOFF_MINUTES', 0),
  PROOF_RETENTION_DAYS: num('PROOF_RETENTION_DAYS', 90),
  REMINDER_GAP_HOURS: 2,
  SESSION_DAYS: 90,
  UNDO_SECONDS: 10,
  LATE_OUT_HOURS: 2,
  NUDGE_HOURS: 6,
  MAX_UPLOAD_BYTES: 5 * 1024 * 1024,
};
export const TZ_OFFSET_MS = 5.5 * 3600_000; // Asia/Kolkata has no daylight saving

export type Env = {
  APP_SECRET: string; // signs the 5-minute picture links
  JOB_SECRET: string; // the scheduler's own secret
  FIREBASE_SERVICE_ACCOUNT?: string;
  FIREBASE_APP_CONFIG?: string; // public: apiKey, appId, projectId, senderId
  LATEST_APP_BUILD?: string;
  DOWNLOAD_URL?: string;
  TRUST_PROXY?: string;
  TEST_CLOCK?: string;
};
