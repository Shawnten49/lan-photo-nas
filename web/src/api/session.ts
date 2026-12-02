import type { AuthUser } from "./types";

const TOKEN_KEY = "lanphotonas.access_token";
const USER_KEY = "lanphotonas.user";

export interface StoredSession {
  token: string;
  user: AuthUser;
}

export function readStoredSession(): StoredSession | null {
  const token = localStorage.getItem(TOKEN_KEY);
  const rawUser = localStorage.getItem(USER_KEY);
  if (!token || !rawUser) return null;
  try {
    const user = JSON.parse(rawUser) as AuthUser;
    if (!user?.id || !user.username || !user.display_name) return null;
    return { token, user };
  } catch {
    return null;
  }
}

export function writeStoredSession(session: StoredSession): void {
  localStorage.setItem(TOKEN_KEY, session.token);
  localStorage.setItem(USER_KEY, JSON.stringify(session.user));
}

export function clearStoredSession(): void {
  localStorage.removeItem(TOKEN_KEY);
  localStorage.removeItem(USER_KEY);
}

export function currentAccessToken(): string {
  return localStorage.getItem(TOKEN_KEY) ?? "";
}

export function appendAccessToken(path: string): string {
  const token = currentAccessToken();
  if (!token) return path;
  const tokenProtectedAsset =
    path.startsWith("/api/media/thumbnail/") ||
    path.startsWith("/api/media/raw/") ||
    path.startsWith("/api/faces/avatars/");
  if (tokenProtectedAsset) {
    const separator = path.includes("?") ? "&" : "?";
    return `${path}${separator}access_token=${encodeURIComponent(token)}`;
  }
  return path;
}
