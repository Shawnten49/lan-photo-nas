import { onBeforeUnmount, onMounted, ref } from "vue";
import {
  DOWNLOAD_REQUEST_ENDPOINT,
  type DownloadPlatformId,
} from "../config/links";
import { i18n } from "../i18n";

type CooldownMap = Record<DownloadPlatformId, number>;

interface DownloadResponse {
  downloadUrl?: string;
  error?: string;
  retryAfter?: number;
}

const COOLDOWN_MS = 30_000;
const STORAGE_KEY = "lanphotonas-download-cooldowns";
const EMPTY_COOLDOWNS: CooldownMap = {
  macos: 0,
  windows: 0,
  android: 0,
};

function readStoredCooldowns(): CooldownMap {
  try {
    const stored = JSON.parse(localStorage.getItem(STORAGE_KEY) ?? "{}") as Partial<CooldownMap>;
    return {
      macos: Number(stored.macos) || 0,
      windows: Number(stored.windows) || 0,
      android: Number(stored.android) || 0,
    };
  } catch {
    return { ...EMPTY_COOLDOWNS };
  }
}

export function useDownloadGuard() {
  const busyPlatform = ref<DownloadPlatformId | null>(null);
  const downloadError = ref("");
  const now = ref(Date.now());
  const cooldowns = ref<CooldownMap>({ ...EMPTY_COOLDOWNS });
  let clockTimer: ReturnType<typeof setInterval> | undefined;

  function updateCountdown() {
    now.value = Date.now();
  }

  function syncCooldowns() {
    cooldowns.value = readStoredCooldowns();
    updateCountdown();
  }

  function persistCooldowns(next: CooldownMap) {
    cooldowns.value = next;
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
    } catch {
      // In-memory cooldown still protects this tab when storage is unavailable.
    }
    updateCountdown();
  }

  function cooldownRemaining(platform: DownloadPlatformId): number {
    return Math.max(0, Math.ceil((cooldowns.value[platform] - now.value) / 1000));
  }

  function isPreparing(platform: DownloadPlatformId): boolean {
    return busyPlatform.value === platform;
  }

  async function requestDownload(platform: DownloadPlatformId) {
    if (busyPlatform.value) return;
    const remaining = cooldownRemaining(platform);
    if (remaining > 0) {
      downloadError.value = i18n.global.t("download.cooldownError", {
        seconds: remaining,
      });
      return;
    }

    busyPlatform.value = platform;
    downloadError.value = "";
    try {
      const response = await fetch(DOWNLOAD_REQUEST_ENDPOINT, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "same-origin",
        body: JSON.stringify({ platform }),
      });

      const payload = (await response.json().catch(() => ({}))) as DownloadResponse;
      if (!response.ok || !payload.downloadUrl) {
        const waitSeconds = Number(payload.retryAfter) || 0;
        if (waitSeconds > 0) {
          persistCooldowns({
            ...cooldowns.value,
            [platform]: Date.now() + waitSeconds * 1000,
          });
        }
        throw new Error(
          waitSeconds > 0
            ? i18n.global.t("download.tooFrequent", { seconds: waitSeconds })
            : payload.error || i18n.global.t("download.unavailable"),
        );
      }

      persistCooldowns({
        ...cooldowns.value,
        [platform]: Date.now() + COOLDOWN_MS,
      });
      window.location.assign(payload.downloadUrl);
    } catch (error) {
      downloadError.value =
        error instanceof Error
          ? error.message
          : i18n.global.t("download.failed");
    } finally {
      busyPlatform.value = null;
    }
  }

  onMounted(() => {
    syncCooldowns();
    clockTimer = setInterval(updateCountdown, 1000);
    window.addEventListener("storage", syncCooldowns);
  });

  onBeforeUnmount(() => {
    if (clockTimer) clearInterval(clockTimer);
    window.removeEventListener("storage", syncCooldowns);
  });

  return {
    busyPlatform,
    cooldownRemaining,
    downloadError,
    isPreparing,
    requestDownload,
  };
}
