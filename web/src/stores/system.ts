import { reactive } from "vue";
import { getApiErrorMessage } from "../api/client";
import { getSystemCapabilities } from "../api/system";
import type { SystemCapabilities } from "../api/types";

const state = reactive({
  capabilities: {
    face_recognition: false,
  } as SystemCapabilities,
  loaded: false,
  loading: false,
  error: "",
});

let loadPromise: Promise<void> | null = null;

async function loadCapabilities(): Promise<void> {
  if (loadPromise) return loadPromise;
  state.loading = true;
  state.error = "";
  loadPromise = (async () => {
    try {
      state.capabilities = await getSystemCapabilities();
    } catch (error) {
      state.capabilities = { face_recognition: false };
      state.error = getApiErrorMessage(error);
    } finally {
      state.loading = false;
      state.loaded = true;
      loadPromise = null;
    }
  })();
  return loadPromise;
}

function reset(): void {
  state.capabilities = { face_recognition: false };
  state.loaded = false;
  state.loading = false;
  state.error = "";
  loadPromise = null;
}

export function useSystemStore() {
  return {
    state,
    loadCapabilities,
    reset,
  };
}
