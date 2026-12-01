type DownloadPlatform = "macos" | "windows" | "android";

interface Env {
  DOWNLOAD_DB: D1Database;
  DOWNLOAD_GATEWAY_URL: string;
  DOWNLOAD_OBJECTS_JSON: string;
  DOWNLOAD_RATE_SALT: string;
}

interface DownloadRequest {
  platform?: unknown;
}

interface RateLimitRow {
  download_count: number;
  window_started_at: number;
  last_download_at: number;
}

const PLATFORMS = new Set<DownloadPlatform>(["macos", "windows", "android"]);
const WINDOW_MS = 10 * 60 * 1000;
const COOLDOWN_MS = 30 * 1000;
const MAX_DOWNLOADS_PER_WINDOW = 3;
const TICKET_TTL_MS = 90 * 1000;

function json(
  payload: Record<string, unknown>,
  status = 200,
  extraHeaders: HeadersInit = {},
): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      ...extraHeaders,
    },
  });
}

function parseObjectKeys(value: string): Record<DownloadPlatform, string> {
  let parsed: unknown;
  try {
    parsed = JSON.parse(value);
  } catch {
    throw new Error("DOWNLOAD_OBJECTS_JSON is not valid JSON");
  }
  if (!parsed || typeof parsed !== "object") {
    throw new Error("DOWNLOAD_OBJECTS_JSON must be an object");
  }

  const result = {} as Record<DownloadPlatform, string>;
  for (const platform of PLATFORMS) {
    const key = (parsed as Record<string, unknown>)[platform];
    if (typeof key !== "string" || !key.trim()) {
      throw new Error(`Missing R2 object key for ${platform}`);
    }
    result[platform] = key.trim();
  }
  return result;
}

async function hashSubject(ip: string, salt: string): Promise<string> {
  const data = new TextEncoder().encode(`${ip}|${salt}`);
  const digest = await crypto.subtle.digest("SHA-256", data);
  return [...new Uint8Array(digest)]
    .map((byte) => byte.toString(16).padStart(2, "0"))
    .join("");
}

export const onRequestGet: PagesFunction<Env> = async () =>
  json({ error: "method_not_allowed" }, 405, { Allow: "POST" });

export const onRequestPost: PagesFunction<Env> = async (context) => {
  const { request, env } = context;

  if (!env.DOWNLOAD_RATE_SALT) {
    return json({ error: "下载安全服务尚未配置，请稍后重试。" }, 503);
  }

  let body: DownloadRequest;
  try {
    body = (await request.json()) as DownloadRequest;
  } catch {
    return json({ error: "请求格式无效。" }, 400);
  }

  const platform = body.platform;
  if (!PLATFORMS.has(platform as DownloadPlatform)) {
    return json({ error: "不支持的下载平台。" }, 400);
  }

  let objectKeys: Record<DownloadPlatform, string>;
  try {
    objectKeys = parseObjectKeys(env.DOWNLOAD_OBJECTS_JSON);
  } catch (error) {
    console.error(error);
    return json({ error: "下载文件配置错误。" }, 503);
  }

  const gatewayUrl = env.DOWNLOAD_GATEWAY_URL?.replace(/\/+$/, "");
  if (!gatewayUrl) {
    return json({ error: "下载网关尚未配置。" }, 503);
  }

  const remoteIp = request.headers.get("CF-Connecting-IP") || "unknown";
  const subjectHash = await hashSubject(remoteIp, env.DOWNLOAD_RATE_SALT);
  const now = Date.now();
  const rateLimit = await env.DOWNLOAD_DB.prepare(
    `
      INSERT INTO download_rate_limits (
        subject_hash,
        platform,
        window_started_at,
        last_download_at,
        download_count
      )
      VALUES (?, ?, ?, ?, 1)
      ON CONFLICT(subject_hash, platform) DO UPDATE SET
        window_started_at = CASE
          WHEN excluded.last_download_at - download_rate_limits.window_started_at >= ?
            THEN excluded.last_download_at
          ELSE download_rate_limits.window_started_at
        END,
        download_count = CASE
          WHEN excluded.last_download_at - download_rate_limits.window_started_at >= ?
            THEN 1
          ELSE download_rate_limits.download_count + 1
        END,
        last_download_at = excluded.last_download_at
      WHERE download_rate_limits.last_download_at <= ?
      RETURNING download_count, window_started_at, last_download_at
    `,
  )
    .bind(
      subjectHash,
      platform,
      now,
      now,
      WINDOW_MS,
      WINDOW_MS,
      now - COOLDOWN_MS,
    )
    .first<RateLimitRow>();

  if (!rateLimit) {
    return json(
      { error: "请求过于频繁，请稍后再试。", retryAfter: 30 },
      429,
      { "Retry-After": "30" },
    );
  }

  if (rateLimit.download_count > MAX_DOWNLOADS_PER_WINDOW) {
    const retryAfter = Math.max(
      1,
      Math.ceil(
        (rateLimit.window_started_at + WINDOW_MS - now) / 1000,
      ),
    );
    return json(
      { error: "下载次数过多，请稍后再试。", retryAfter },
      429,
      { "Retry-After": String(retryAfter) },
    );
  }

  const ticketId = crypto.randomUUID();
  const expiresAt = now + TICKET_TTL_MS;
  await env.DOWNLOAD_DB.prepare(
    `
      INSERT INTO download_tickets (
        ticket_id,
        platform,
        object_key,
        created_at,
        expires_at
      )
      VALUES (?, ?, ?, ?, ?)
    `,
  )
    .bind(ticketId, platform, objectKeys[platform as DownloadPlatform], now, expiresAt)
    .run();

  return json({
    downloadUrl: `${gatewayUrl}/download?ticket=${encodeURIComponent(ticketId)}`,
    expiresAt,
  });
};
