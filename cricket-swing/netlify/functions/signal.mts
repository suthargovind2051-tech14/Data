import type { Config } from "@netlify/functions";
import { getStore } from "@netlify/blobs";
import { handle } from "../../lib/signal-core.mjs";

export default async (req: Request) => handle(req, getStore({ name: "pairing", consistency: "strong" }));

export const config: Config = {
  path: "/api/signal",
  rateLimit: { action: "rate_limit", aggregateBy: ["ip", "domain"], windowSize: 60, windowLimit: 200 },
};
