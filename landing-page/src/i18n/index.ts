import { createI18n } from "vue-i18n";
import en from "../locales/en.json";
import zh from "../locales/zh.json";

export type SiteLocale = "zh" | "en";

const STORAGE_KEY = "lanphoto_landing_locale";

function nest(source: Record<string, string>): Record<string, unknown> {
  const result: Record<string, unknown> = {};
  for (const [key, value] of Object.entries(source)) {
    const parts = key.split(".");
    let cursor = result;
    for (const part of parts.slice(0, -1)) {
      if (!cursor[part] || typeof cursor[part] !== "object") cursor[part] = {};
      cursor = cursor[part] as Record<string, unknown>;
    }
    cursor[parts.at(-1)!] = value;
  }
  return result;
}

function systemLocale(): SiteLocale {
  const languages = navigator.languages?.length
    ? navigator.languages
    : [navigator.language];
  return languages.some((language) => language.toLowerCase().startsWith("zh"))
    ? "zh"
    : "en";
}

function storedLocale(): SiteLocale | null {
  const stored = localStorage.getItem(STORAGE_KEY);
  return stored === "zh" || stored === "en" ? stored : null;
}

const initialLocale = storedLocale() ?? systemLocale();

export const i18n = createI18n<false>({
  legacy: false,
  globalInjection: true,
  locale: initialLocale,
  fallbackLocale: "en",
  messages: {
    zh: nest(zh) as never,
    en: nest(en) as never,
  },
});

export function currentSiteLocale(): SiteLocale {
  return String(i18n.global.locale.value) === "zh" ? "zh" : "en";
}

export function setSiteLocale(locale: SiteLocale): void {
  i18n.global.locale.value = locale as never;
  localStorage.setItem(STORAGE_KEY, locale);
  applySeo(locale);
}

export function applySeo(locale = currentSiteLocale()): void {
  document.documentElement.lang = locale === "zh" ? "zh-CN" : "en";
  const t = i18n.global.t;
  document.title = t("meta.title");

  const setMeta = (selector: string, content: string): void => {
    document.querySelector(selector)?.setAttribute("content", content);
  };
  setMeta('meta[name="description"]', t("meta.description"));
  setMeta('meta[name="keywords"]', t("meta.keywords"));
  setMeta('meta[property="og:title"]', t("meta.ogTitle"));
  setMeta('meta[property="og:description"]', t("meta.ogDescription"));
  setMeta('meta[property="og:locale"]', locale === "zh" ? "zh_CN" : "en_US");
  setMeta('meta[name="twitter:title"]', t("meta.ogTitle"));
  setMeta('meta[name="twitter:description"]', t("meta.twitterDescription"));

  const schemaElement = document.querySelector("#software-schema");
  if (schemaElement) {
    try {
      const schema = JSON.parse(schemaElement.textContent ?? "{}");
      schema.description = t("meta.schemaDescription");
      if (Array.isArray(schema.offers)) {
        if (schema.offers[0]) {
          schema.offers[0].name = t("pricing.freeName");
          schema.offers[0].priceCurrency = locale === "zh" ? "CNY" : "USD";
        }
        if (schema.offers[1]) {
          schema.offers[1].name = t("pricing.proName");
          schema.offers[1].price = locale === "zh" ? "39" : "12.99";
          schema.offers[1].priceCurrency = locale === "zh" ? "CNY" : "USD";
        }
      }
      schemaElement.textContent = JSON.stringify(schema);
    } catch {
      // Keep the static schema if it cannot be parsed.
    }
  }
}
