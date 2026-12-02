import axios, { AxiosError } from "axios";
import { currentLocale, i18n } from "../i18n";
import {
  appendAccessToken,
  clearStoredSession,
  currentAccessToken,
} from "./session";

const configuredBase = (import.meta.env.VITE_API_BASE ?? "").replace(/\/$/, "");

export const apiClient = axios.create({
  baseURL: configuredBase,
  timeout: 30_000,
  headers: {
    Accept: "application/json",
  },
});

apiClient.interceptors.request.use((config) => {
  const token = currentAccessToken();
  if (token) config.headers.set("Authorization", `Bearer ${token}`);
  config.headers.set(
    "Accept-Language",
    currentLocale() === "zh" ? "zh-CN" : "en",
  );
  return config;
});

apiClient.interceptors.response.use(
  (response) => response,
  (error: AxiosError) => {
    if (error.response?.status === 401) {
      clearStoredSession();
      window.dispatchEvent(new CustomEvent("lanphoto:unauthorized"));
    }
    if (error.response?.status === 402) {
      const payload = (error.response.data ?? {}) as Record<string, unknown>;
      const message = typeof payload.message === "string"
        ? payload.message
        : i18n.global.t("error.trialLimit");
      window.dispatchEvent(
        new CustomEvent("lanphoto:license-required", {
          detail: { message },
        }),
      );
    }
    return Promise.reject(error);
  },
);

export function assetUrl(path: string): string {
  if (!path) return "";
  if (/^https?:\/\//i.test(path) || path.startsWith("blob:")) return path;
  const authenticated = appendAccessToken(path.startsWith("/") ? path : `/${path}`);
  return `${configuredBase}${authenticated}`;
}

export function getApiErrorMessage(error: unknown): string {
  if (!axios.isAxiosError(error)) {
    return error instanceof Error
      ? error.message
      : i18n.global.t("error.requestFailed");
  }
  const axiosError = error as AxiosError<Record<string, unknown>>;
  const payload = axiosError.response?.data;
  if (payload) {
    if (payload.error === "disk_offline") {
      const diskName = typeof payload.disk_name === "string"
        ? payload.disk_name
        : i18n.global.t("common.storage");
      return i18n.global.t("error.diskDisconnected", { disk: diskName });
    }
    if (payload.error === "trial_limit_reached") {
      return i18n.global.t("error.trialLimit");
    }
    if (payload.error === "pro_feature_required") {
      return i18n.global.t("error.proFeature");
    }
    if (typeof payload.detail === "string") return payload.detail;
    if (typeof payload.msg === "string") return payload.msg;
    if (Array.isArray(payload.detail)) {
      const messages = payload.detail
        .map((entry) => {
          if (
            entry &&
            typeof entry === "object" &&
            "msg" in entry &&
            typeof entry.msg === "string"
          ) {
            return entry.msg;
          }
          return null;
        })
        .filter((entry): entry is string => Boolean(entry));
      if (messages.length) return messages.join("；");
    }
    if (typeof payload.message === "string") return payload.message;
    if (typeof payload.error === "string") return payload.error;
  }
  if (axiosError.code === "ECONNABORTED") {
    return i18n.global.t("error.timeout");
  }
  if (!axiosError.response) return i18n.global.t("error.unreachable");
  return i18n.global.t("error.httpStatus", {
    status: axiosError.response.status,
  });
}

