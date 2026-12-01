interface Env {
  DOWNLOAD_DB: D1Database;
  DOWNLOADS: R2Bucket;
}

interface TicketRow {
  platform: string;
  object_key: string;
}

const CONTENT_TYPES: Record<string, string> = {
  apk: "application/vnd.android.package-archive",
  dmg: "application/x-apple-diskimage",
  exe: "application/vnd.microsoft.portable-executable",
};

function errorResponse(
  error: string,
  status: number,
  extraHeaders: HeadersInit = {},
): Response {
  return new Response(JSON.stringify({ error }), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      ...extraHeaders,
    },
  });
}

function safeFilename(objectKey: string, platform: string): string {
  const candidate = objectKey.split("/").pop() || `LanPhotoNAS-${platform}`;
  return candidate.replace(/[^\w.-]+/g, "_");
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);

    if (url.pathname === "/health" && request.method === "GET") {
      return Response.json({ status: "ok" });
    }
    if (url.pathname !== "/download") {
      return errorResponse("Not found", 404);
    }
    if (request.method !== "GET") {
      return errorResponse("Method not allowed", 405, { Allow: "GET" });
    }

    const ticketId = url.searchParams.get("ticket")?.trim();
    if (!ticketId || ticketId.length > 128) {
      return errorResponse("Invalid or missing download ticket", 400);
    }

    const now = Date.now();
    const ticket = await env.DOWNLOAD_DB.prepare(
      `
        UPDATE download_tickets
        SET consumed_at = ?
        WHERE ticket_id = ?
          AND consumed_at IS NULL
          AND expires_at >= ?
        RETURNING platform, object_key
      `,
    )
      .bind(now, ticketId, now)
      .first<TicketRow>();

    if (!ticket) {
      return errorResponse("Download ticket is invalid, expired, or already used", 410);
    }

    const object = await env.DOWNLOADS.get(ticket.object_key);
    if (!object) {
      console.error("R2 object is missing", { objectKey: ticket.object_key });
      return errorResponse("Download file is temporarily unavailable", 404);
    }

    const filename = safeFilename(ticket.object_key, ticket.platform);
    const extension = filename.split(".").pop()?.toLowerCase() || "";
    const headers = new Headers({
      "Cache-Control": "private, no-store, max-age=0",
      "Content-Disposition": `attachment; filename="${filename}"`,
      "Content-Length": String(object.size),
      "Content-Type": CONTENT_TYPES[extension] || "application/octet-stream",
      "X-Content-Type-Options": "nosniff",
    });
    if (object.httpEtag) headers.set("ETag", object.httpEtag);

    return new Response(object.body, { status: 200, headers });
  },
};
