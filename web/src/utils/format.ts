import { currentIntlLocale, i18n } from "../i18n";

export function formatBytes(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return "0 B";
  const units = ["B", "KB", "MB", "GB", "TB", "PB"];
  const exponent = Math.min(
    Math.floor(Math.log(bytes) / Math.log(1024)),
    units.length - 1,
  );
  const value = bytes / 1024 ** exponent;
  return `${value >= 100 || exponent === 0 ? value.toFixed(0) : value.toFixed(1)} ${units[exponent]}`;
}

export function formatNumber(value: number): string {
  return new Intl.NumberFormat(currentIntlLocale()).format(value);
}

function parseDate(value: string, assumeUtc: boolean): Date {
  const hasZone = /(?:Z|[+-]\d{2}:\d{2})$/i.test(value);
  return new Date(hasZone || !assumeUtc ? value : `${value}Z`);
}

export function formatDate(
  value: string | null,
  withTime = false,
  assumeUtc = true,
): string {
  if (!value) return i18n.global.t("common.never");
  const date = parseDate(value, assumeUtc);
  if (Number.isNaN(date.getTime())) return value;
  return new Intl.DateTimeFormat(currentIntlLocale(), {
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    ...(withTime
      ? {
          hour: "2-digit",
          minute: "2-digit",
          hour12: false,
        }
      : {}),
  }).format(date);
}

export function formatMediaDate(value: string, withTime = false): string {
  return formatDate(value, withTime, false);
}

export function formatDuration(seconds: number): string {
  if (!seconds) return "";
  const total = Math.round(seconds);
  const minutes = Math.floor(total / 60);
  const remainder = total % 60;
  return `${minutes}:${remainder.toString().padStart(2, "0")}`;
}

export function groupLabel(dateValue: string, mode: "day" | "month"): string {
  const date = parseDate(dateValue, false);
  if (mode === "month") {
    return new Intl.DateTimeFormat(currentIntlLocale(), {
      year: "numeric",
      month: "long",
    }).format(date);
  }
  return new Intl.DateTimeFormat(currentIntlLocale(), {
    year: "numeric",
    month: "long",
    day: "numeric",
    weekday: "short",
  }).format(date);
}

export function groupKey(dateValue: string, mode: "day" | "month"): string {
  const date = parseDate(dateValue, false);
  const year = date.getFullYear();
  const month = `${date.getMonth() + 1}`.padStart(2, "0");
  if (mode === "month") return `${year}-${month}`;
  const day = `${date.getDate()}`.padStart(2, "0");
  return `${year}-${month}-${day}`;
}

export function groupDateParts(
  key: string,
  mode: "day" | "month",
): { year: number; month: number; day?: number } {
  const [year, month, day] = key.split("-").map(Number);
  return mode === "day" ? { year, month, day } : { year, month };
}

