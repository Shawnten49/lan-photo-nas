/**
 * 官网统一外链配置
 *
 * 安装包不再暴露公开直链，下载统一经过 Pages Function 获取一次性票据。
 */
export type DownloadPlatformId = "macos" | "windows" | "android";

export const DOWNLOAD_REQUEST_ENDPOINT = "/api/download/start";

export const PURCHASE_URL = "https://mbd.pub/o/bread/YZaWmppvaQ==";

export const PERSONAL_HOME_URL = "https://www.shawn99.top/";

export const SUPPORT_CONTACT = {
  wechat: "Shuffle_s",
  email: "1633538293@qq.com",
} as const;

export const SYSTEM_REQUIREMENTS = {
  macOS: "支持 macOS 12.0+（Apple Silicon & Intel）",
  Windows: "支持 Windows 10 / 11（64 位）",
  Android: "支持 Android 10.0+（安装包仅 9.1MB）",
} as const;
