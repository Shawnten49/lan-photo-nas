/**
 * 官网统一外链配置
 *
 * 上线前请将下载地址、购买地址与售后信息替换为真实值。
 * 下载地址建议直接使用对象存储或稳定网盘的公开直链。
 */
export const DOWNLOAD_URLS = {
  macOS: "https://your-download-host.example/LanPhotoNAS-macOS-universal.dmg",
  Windows: "https://your-download-host.example/LanPhotoNAS-Windows-x64.exe",
  Android: "https://your-download-host.example/LanPhotoNAS-Android.apk",
} as const;

export const PURCHASE_URL = "https://your-store-link.example/lanphotonas-pro";

export const PERSONAL_HOME_URL = "https://www.shawn99.top/";

export const SUPPORT_CONTACT = {
  wechat: "LanPhotoNAS 售后（请替换）",
  email: "support@example.com",
} as const;

export const SYSTEM_REQUIREMENTS = {
  macOS: "支持 macOS 12.0+（Apple Silicon & Intel）",
  Windows: "支持 Windows 10 / 11（64 位）",
  Android: "支持 Android 10.0+（安装包仅 9.1MB）",
} as const;
