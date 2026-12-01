import axios, { AxiosError } from "axios";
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
        : "免费试用额度已用完，请激活专业版继续使用";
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
    return error instanceof Error ? error.message : "请求失败，请稍后重试";
  }
  const axiosError = error as AxiosError<Record<string, unknown>>;
  const payload = axiosError.response?.data;
  if (payload) {
    if (payload.error === "disk_offline") {
      const diskName =
        typeof payload.disk_name === "string" ? payload.disk_name : "目标硬盘";
      return `${diskName} 当前未连接，请接入硬盘后重试`;
    }
    if (typeof payload.detail === "string") return payload.detail;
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
    return "请求超时，请检查 LAN 连接";
  }
  if (!axiosError.response) return "无法连接 LanPhotoNAS 服务";
  return `请求失败（HTTP ${axiosError.response.status}）`;
}

