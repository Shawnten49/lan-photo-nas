import { computed, reactive } from "vue";
import { apiClient, getApiErrorMessage } from "../api/client";
import {
  clearStoredSession,
  readStoredSession,
  writeStoredSession,
} from "../api/session";
import type { AuthUser, LoginResponse } from "../api/types";

const stored = readStoredSession();
const state = reactive({
  token: stored?.token ?? "",
  user: stored?.user ?? null as AuthUser | null,
  loginBusy: false,
  error: "",
});

const isAuthenticated = computed(() => Boolean(state.token && state.user));

export async function login(username: string, password: string): Promise<void> {
  state.loginBusy = true;
  state.error = "";
  try {
    const { data } = await apiClient.post<LoginResponse>("/api/auth/login", {
      username,
      password,
    });
    state.token = data.access_token;
    state.user = data.user;
    writeStoredSession({ token: data.access_token, user: data.user });
  } catch (error) {
    state.error = getApiErrorMessage(error);
    throw error;
  } finally {
    state.loginBusy = false;
  }
}

export function restoreSession(): void {
  const session = readStoredSession();
  state.token = session?.token ?? "";
  state.user = session?.user ?? null;
}

export function logout(): void {
  clearStoredSession();
  state.token = "";
  state.user = null;
  state.error = "";
}

export function useAuthStore() {
  return { state, isAuthenticated, login, restoreSession, logout };
}
