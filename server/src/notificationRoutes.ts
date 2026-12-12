// Push notification relay: device registration, per-service prefs, and the
// webhook receiver Sonarr/Radarr/Lidarr/Overseerr actually call. Split into
// two routers deliberately, not one - `notificationRouter` (mounted at
// /api/notifications with requireAuth in index.ts) and
// `notificationWebhookRouter` (mounted at /api/webhooks, NOT authenticated,
// since Sonarr/Radarr/etc. have no way to present a session cookie or
// Bearer header). They can't share a path prefix: Express applies
// app.use()'s middleware to any request matching that prefix regardless of
// whether a route inside the router actually matches, so a
// /api/notifications/webhook/... sub-path mounted under the same
// requireAuth'd prefix would still 401 before ever reaching the webhook
// logic. The secret embedded in the webhook URL itself is the only auth it
// gets (see getOrCreateNotificationWebhookSecret in store.ts).
import { Router } from 'express';
import rateLimit from 'express-rate-limit';
import webpush from 'web-push';
import { requireAdmin, validateIdParam } from './auth';
import { parseNotificationPayload } from './services/notificationPayloads';
import {
  getNotificationPrefs,
  getNotificationWebhookSecret,
  getOrCreateNotificationWebhookSecret,
  getOrCreateVapidKeys,
  getPushDevices,
  getWebhookCallback,
  registerPushDevice,
  removePushDevice,
  setNotificationPrefs,
  setWebhookCallback,
} from './store';
import crypto from 'crypto';
import { isSafeId, isServiceName, ServiceName, VapidKeys, WebhookCallback } from './types';

export const notificationRouter = Router();
export const notificationWebhookRouter = Router();
notificationRouter.param('profileId', validateIdParam);
notificationWebhookRouter.param('profileId', validateIdParam);
notificationWebhookRouter.param('userId', validateIdParam);

// The contact address push services see for this server (the VAPID subject).
// Apple rejects every push with 403 BadJwtToken unless it's a real-looking
// mailto: or https:// address (`@localhost` fails - that broke all iOS
// pushes, GitHub issue 1); Google and Mozilla don't check. The project URL is
// a default that works with no setup. Not tied to existing subscriptions, so
// it can change freely.
const DEFAULT_VAPID_SUBJECT = 'https://github.com/jaso1000/WalkerLab';

// WALKERLAB_VAPID_SUBJECT: a plain email, a mailto: or an https:// address.
// Anything unusable falls back to the default with a warning, rather than
// breaking every push.
export function vapidSubject(): string {
  const raw = process.env.WALKERLAB_VAPID_SUBJECT?.trim();
  if (!raw) return DEFAULT_VAPID_SUBJECT;
  const subject = /^(mailto:|https:)/i.test(raw) ? raw : `mailto:${raw}`;
  const usable = /^mailto:[^\s@]+@[^\s@]+\.[^\s@]+$/i.test(subject) || /^https:\/\/[^\s/]+\.[^\s/]+/i.test(subject);
  if (usable) return subject;
  console.warn('[notifications] WALKERLAB_VAPID_SUBJECT is not a valid email or https:// address - using the default.');
  return DEFAULT_VAPID_SUBJECT;
}

// Lazily generates (once, on first need) and configures this instance's own
// VAPID identity - can't happen at module load, since store.ts's data isn't
// loaded until initStore() runs in index.ts's main(), which happens after
// this file's imports are evaluated. Idempotent past the first call.
let vapidConfigured = false;
function ensureVapidConfigured(): VapidKeys {
  const keys = getOrCreateVapidKeys();
  if (!vapidConfigured) {
    webpush.setVapidDetails(vapidSubject(), keys.publicKey, keys.privateKey);
    vapidConfigured = true;
  }
  return keys;
}

// The webhook URL's host+scheme+port comes from this instance's own
// explicitly-configured WebhookCallback (Settings > Push Notifications),
// never from the request that happened to be asking (i.e. never
// req.get('host')) - Sonarr/Radarr/Lidarr/Overseerr typically live on the
// same LAN as this server, and deriving the callback host from whatever
// domain a browser tab happened to be using at the time (which could be a
// public tunnel domain) would send that domain out to every configured
// *arr service, an unwanted leak the user explicitly flagged. One address
// used for every service uniformly - see WebhookCallback's own comment in
// types.ts for why that's simpler than deriving per-service.
function webhookUrl(userId: string, profileId: string, service: ServiceName, secret: string): string | undefined {
  const callback = getWebhookCallback();
  if (!callback) return undefined;
  return `${callback.scheme}://${callback.host}:${callback.port}/api/webhooks/${userId}/${profileId}/${service}/${secret}`;
}

// Every service currently in `notificationPrefs` with a truthy value gets
// its webhook secret resolved (generated on first look if missing) so the
// response can show a real, pasteable URL for each one already enabled -
// omitted (not present in the returned object) for a service whose URL
// can't be built yet (the webhook callback address hasn't been set - see
// webhookUrl() above).
function buildWebhookUrls(userId: string, profileId: string, prefs: Partial<Record<ServiceName, boolean>>): Partial<Record<ServiceName, string>> {
  const urls: Partial<Record<ServiceName, string>> = {};
  for (const [service, enabled] of Object.entries(prefs) as [ServiceName, boolean][]) {
    if (!enabled) continue;
    const secret = getOrCreateNotificationWebhookSecret(userId, profileId, service);
    const url = webhookUrl(userId, profileId, service, secret);
    if (url) urls[service] = url;
  }
  return urls;
}

// Web push only - native switched to fully local polling (see src/lib/
// notificationPolling.ts), so there's nothing to relay to it here anymore.
interface SendResult {
  devices: number; // tried, leaving out expired ones when others are still live
  sent: number; // accepted by the push service
  errors: string[]; // one short, user-facing reason per distinct failure
}

// A short reason for a failed push: which push service, and what it said.
function describePushError(endpoint: string, e: unknown): string {
  const { statusCode, body } = (e instanceof Object ? e : {}) as { statusCode?: number; body?: string };
  let service = 'The push service';
  try {
    const host = new URL(endpoint).hostname;
    if (host.endsWith('.apple.com')) service = 'Apple';
    else if (host.endsWith('.googleapis.com')) service = 'Google';
    else if (host.endsWith('.mozilla.com')) service = 'Mozilla';
  } catch {
    // Malformed endpoint - the generic name is fine.
  }
  if (statusCode === 404 || statusCode === 410) return 'This subscription has expired - enable notifications again on that device.';
  if (statusCode === undefined) return `${service} couldn't be reached from the server.`;
  let reason: unknown;
  try {
    reason = JSON.parse(body ?? '').reason;
  } catch {
    // Not every push service answers with JSON.
  }
  return `${service} rejected the notification (${statusCode}${typeof reason === 'string' ? ` ${reason.slice(0, 60)}` : ''}).`;
}

async function sendToUser(userId: string, title: string, body: string): Promise<SendResult> {
  const devices = getPushDevices(userId);
  if (devices.length === 0) return { devices: 0, sent: 0, errors: [] };
  ensureVapidConfigured();
  const payload = JSON.stringify({ title, body });
  // One device failing never stops the others - a dead/expired subscription
  // fails identically forever, though, so a 404/410 ("Gone" - confirmed
  // live: real FCM 410s in this session's own testing, "push subscription
  // has unsubscribed or expired") gets pruned from the store instead of
  // just logged. Without this, a stale subscription silently fails on
  // every future send with no way for the user to notice anything's
  // wrong - they just stop getting notifications with zero symptom.
  const results = await Promise.all(
    devices.map((d) =>
      webpush.sendNotification(d.subscription, payload).then(() => undefined, (e: unknown) => {
        const reason = describePushError(d.subscription.endpoint, e);
        const statusCode = e instanceof Object && 'statusCode' in e ? (e as { statusCode?: number }).statusCode : undefined;
        if (statusCode === 404 || statusCode === 410) {
          removePushDevice(userId, d.subscription.endpoint);
          console.warn('[notifications] Pruned expired web push subscription:', d.subscription.endpoint);
          return { reason, expired: true };
        }
        console.error('[notifications] Web push send failed:', e);
        return { reason, expired: false };
      })
    )
  );
  // An expired subscription is often just this same browser's previous one
  // (notifications turned off and on again), and it's gone from the store now
  // - only worth reporting when there was nothing else to send to.
  const live = results.filter((r) => !r?.expired);
  const counted = live.length > 0 ? live : results;
  const reasons = counted.flatMap((r) => (r ? [r.reason] : []));
  return { devices: counted.length, sent: counted.length - reasons.length, errors: [...new Set(reasons)] };
}

notificationRouter.post('/register-device', (req, res) => {
  const { subscription, profileId } = (req.body ?? {}) as {
    subscription?: { endpoint?: string; keys?: { p256dh?: string; auth?: string } };
    profileId?: string;
  };
  if (!isSafeId(profileId)) {
    res.status(400).json({ error: 'profileId is required.' });
    return;
  }
  if (!subscription || typeof subscription.endpoint !== 'string' || !subscription.keys?.p256dh || !subscription.keys?.auth) {
    res.status(400).json({ error: 'subscription is required.' });
    return;
  }
  registerPushDevice(req.userId!, {
    subscription: { endpoint: subscription.endpoint, keys: { p256dh: subscription.keys.p256dh, auth: subscription.keys.auth } },
    profileId,
  });
  res.json({ ok: true });
});

// Whether the server still has this browser's subscription for this account.
// The browser's own copy outlives a server-side prune, so on its own it can't
// say whether notifications really work here.
notificationRouter.post('/device-status', (req, res) => {
  const endpoint: unknown = req.body?.endpoint;
  res.json({ registered: getPushDevices(req.userId!).some((d) => d.subscription.endpoint === endpoint) });
});

notificationRouter.get('/vapid-public-key', (_req, res) => {
  const keys = ensureVapidConfigured();
  res.json({ publicKey: keys.publicKey });
});

// Any authenticated user can read this (the settings screen needs it to
// show the current value), but only an admin can change it - it's a fact
// about the whole deployment's network reachability, not a per-account
// preference, and a wrong value silently breaks webhook auto-setup for
// every user on this instance.
notificationRouter.get('/webhook-callback', (_req, res) => {
  res.json(getWebhookCallback());
});

notificationRouter.put('/webhook-callback', requireAdmin, (req, res) => {
  const { scheme, host, port } = (req.body ?? {}) as { scheme?: string; host?: string; port?: number };
  if (
    (scheme !== 'http' && scheme !== 'https') ||
    typeof host !== 'string' ||
    !host.trim() ||
    typeof port !== 'number' ||
    !Number.isInteger(port) ||
    port < 1 ||
    port > 65535
  ) {
    res.status(400).json({ error: 'scheme must be "http" or "https", host is required, and port must be a valid port number.' });
    return;
  }
  const callback: WebhookCallback = { scheme, host: host.trim(), port };
  setWebhookCallback(callback);
  res.json(callback);
});

notificationRouter.get('/prefs/:profileId', (req, res) => {
  const prefs = getNotificationPrefs(req.userId!, req.params.profileId);
  res.json({ prefs, webhookUrls: buildWebhookUrls(req.userId!, req.params.profileId, prefs) });
});

notificationRouter.put('/prefs/:profileId', (req, res) => {
  const prefs = (req.body ?? {}) as Partial<Record<ServiceName, boolean>>;
  const clean: Partial<Record<ServiceName, boolean>> = {};
  for (const [service, enabled] of Object.entries(prefs)) {
    if (isServiceName(service) && typeof enabled === 'boolean') clean[service] = enabled;
  }
  setNotificationPrefs(req.userId!, req.params.profileId, clean);
  res.json({ prefs: clean, webhookUrls: buildWebhookUrls(req.userId!, req.params.profileId, clean) });
});

notificationRouter.post('/test/:profileId', async (req, res) => {
  const result = await sendToUser(req.userId!, 'WalkerLab', 'Test notification - if you can see this, it works.');
  if (result.devices === 0) {
    res.status(400).json({ error: 'No registered devices found for this account.' });
    return;
  }
  // Delivery failures are part of a normal answer (some devices may have
  // worked), so this is a 200 and the client words it from the counts.
  res.json(result);
});

// Publicly reachable and unauthenticated by nature (see header comment) -
// the per-service secret is cryptographically strong enough that brute-
// forcing it isn't realistic, but a generous per-IP rate limit is still
// cheap defense-in-depth against abuse, same reasoning as authRoutes.ts's
// own login limiter.
const webhookLimiter = rateLimit({
  windowMs: 15 * 60 * 1000,
  limit: 60,
  standardHeaders: true,
  legacyHeaders: false,
});

// userId/profileId/service/secret are all taken from the URL itself
// (there's no session to derive them from), and the secret is the only
// thing standing in for auth here.
notificationWebhookRouter.post('/:userId/:profileId/:service/:secret', webhookLimiter, async (req, res) => {
  const { userId, profileId, service, secret } = req.params;
  if (!isServiceName(service)) {
    res.status(404).json({ error: 'Unknown service.' });
    return;
  }
  const expected = getNotificationWebhookSecret(userId, profileId, service);
  // Constant-time compare so response timing can't leak how much of a
  // guessed secret was right.
  const given = Buffer.from(secret);
  const wanted = expected ? Buffer.from(expected) : undefined;
  if (!wanted || wanted.length !== given.length || !crypto.timingSafeEqual(wanted, given)) {
    res.status(404).json({ error: 'Not found.' });
    return;
  }
  // Toggled off since this URL was generated - a stale webhook config left
  // behind in Sonarr/Radarr/etc. after disabling never sends a push.
  if (getNotificationPrefs(userId, profileId)[service] !== true) {
    res.json({ ok: true, skipped: 'disabled' });
    return;
  }
  const content = parseNotificationPayload(service, req.body);
  if (!content) {
    res.json({ ok: true, skipped: 'unrecognized-event' });
    return;
  }
  // Always 200, even if a push failed: Sonarr/Radarr/Lidarr refuse to save a
  // webhook whose test call errors, and they can't fix a push problem anyway.
  const { sent } = await sendToUser(userId, content.title, content.body);
  res.json({ ok: true, sent });
});
