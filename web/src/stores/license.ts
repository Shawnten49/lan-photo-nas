import { computed, reactive } from "vue";
import {
  activateLicense as activateLicenseRequest,
  getLicenseStatus,
} from "../api/license";
import { getApiErrorMessage } from "../api/client";
import type { LicenseStatus } from "../api/types";

const emptyStatus: LicenseStatus | null = null;
const state = reactive({
  status: emptyStatus as LicenseStatus | null,
  loading: false,
  activating: false,
  modalOpen: false,
  guideMessage: "",
  error: "",
});

let loadPromise: Promise<void> | null = null;

const usedPercent = computed(() => {
  if (!state.status || state.status.trial_limit <= 0) return 0;
  return Math.min(
    100,
    Math.round(
      (state.status.current_count / state.status.trial_limit) * 100,
    ),
  );
});

async function loadStatus(): Promise<void> {
  if (loadPromise) return loadPromise;
  state.loading = true;
  loadPromise = (async () => {
    try {
      state.status = await getLicenseStatus();
      state.error = "";
    } catch (error) {
      state.error = getApiErrorMessage(error);
    } finally {
      state.loading = false;
      loadPromise = null;
    }
  })();
  return loadPromise;
}

function openModal(message = ""): void {
  state.modalOpen = true;
  state.guideMessage = message;
  state.error = "";
  if (!state.status && !loadPromise) void loadStatus();
}

function closeModal(): void {
  if (state.activating) return;
  state.modalOpen = false;
  state.guideMessage = "";
  state.error = "";
}

async function activateLicense(licenseKey: string): Promise<LicenseStatus> {
  state.activating = true;
  state.error = "";
  try {
    const status = await activateLicenseRequest(licenseKey);
    state.status = status;
    return status;
  } catch (error) {
    state.error = getApiErrorMessage(error);
    throw error;
  } finally {
    state.activating = false;
  }
}

function reset(): void {
  state.status = null;
  state.loading = false;
  state.activating = false;
  state.modalOpen = false;
  state.guideMessage = "";
  state.error = "";
  loadPromise = null;
}

export function useLicenseStore() {
  return {
    state,
    usedPercent,
    loadStatus,
    activateLicense,
    openModal,
    closeModal,
    reset,
  };
}
