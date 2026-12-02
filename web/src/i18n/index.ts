import { createI18n } from "vue-i18n";
import zh from "../../../shared/i18n/zh.json";
import en from "../../../shared/i18n/en.json";

export type AppLocale = "zh" | "en";

const LOCALE_STORAGE_KEY = "lanphoto_locale";

function flattenToMessages(
  source: Record<string, string>,
): Record<string, unknown> {
  const result: Record<string, unknown> = {};
  for (const [key, value] of Object.entries(source)) {
    const parts = key.split(".");
    let cursor = result;
    for (const part of parts.slice(0, -1)) {
      const next = cursor[part];
      if (!next || typeof next !== "object") cursor[part] = {};
      cursor = cursor[part] as Record<string, unknown>;
    }
    cursor[parts.at(-1)!] = value;
  }
  return result;
}

export function normalizeLocale(value?: string | null): AppLocale {
  return value?.toLowerCase().startsWith("zh") ? "zh" : "en";
}

export function detectSystemLocale(): AppLocale {
  if (typeof navigator === "undefined") return "en";
  const languages = navigator.languages?.length
    ? navigator.languages
    : [navigator.language];
  return languages.some((value) => value.toLowerCase().startsWith("zh"))
    ? "zh"
    : "en";
}

function readStoredLocale(): AppLocale | null {
  try {
    const value = window.localStorage.getItem(LOCALE_STORAGE_KEY);
    return value ? normalizeLocale(value) : null;
  } catch {
    return null;
  }
}

const initialLocale: AppLocale = readStoredLocale() ?? detectSystemLocale();

export const i18n = createI18n<false>({
  legacy: false,
  globalInjection: true,
  locale: initialLocale,
  fallbackLocale: "en",
  messages: {
    zh: flattenToMessages(zh) as never,
    en: flattenToMessages(en) as never,
  },
});

export function currentLocale(): AppLocale {
  return normalizeLocale(String(i18n.global.locale.value));
}

export function currentIntlLocale(): string {
  return currentLocale() === "zh" ? "zh-CN" : "en-US";
}

export function setLocale(locale: AppLocale): void {
  i18n.global.locale.value = locale as never;
  try {
    window.localStorage.setItem(LOCALE_STORAGE_KEY, locale);
  } catch {
    // Private browsing may reject storage writes.
  }
  applyDocumentLocale(locale);
}

export function applyDocumentLocale(locale = currentLocale()): void {
  if (typeof document === "undefined") return;
  document.documentElement.lang = locale === "zh" ? "zh-CN" : "en";
  const description = i18n.global.t("meta.description");
  document
    .querySelector('meta[name="description"]')
    ?.setAttribute("content", description);
}
