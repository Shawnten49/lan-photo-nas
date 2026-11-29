import { computed, reactive } from "vue";
import { getApiErrorMessage } from "../api/client";
import { getDisks } from "../api/disks";
import { getMediaStats } from "../api/media";
import type { MediaStats, StorageDisk } from "../api/types";

const emptyStats: MediaStats = {
  total_items: 0,
  total_images: 0,
  total_videos: 0,
  mac_local_count: 0,
  external_disk_count: 0,
  mac_local_bytes: 0,
  external_disk_bytes: 0,
};

const state = reactive({
  disks: [] as StorageDisk[],
  stats: { ...emptyStats } as MediaStats,
  statsLoading: false,
  disksLoading: false,
  statsError: "",
  disksError: "",
});

async function loadStats(userId?: number): Promise<void> {
  state.statsLoading = true;
  state.statsError = "";
  try {
    state.stats = await getMediaStats(userId);
  } catch (error) {
    state.statsError = getApiErrorMessage(error);
  } finally {
    state.statsLoading = false;
  }
}

async function loadDisks(): Promise<void> {
  state.disksLoading = true;
  state.disksError = "";
  try {
    state.disks = await getDisks();
  } catch (error) {
    state.disksError = getApiErrorMessage(error);
  } finally {
    state.disksLoading = false;
  }
}

async function loadDashboard(): Promise<void> {
  await Promise.all([loadStats(), loadDisks()]);
}

const onlineDisks = computed(() =>
  state.disks.filter((disk) => disk.is_online),
);

export function useNasStore() {
  return {
    state,
    onlineDisks,
    loadStats,
    loadDisks,
    loadDashboard,
  };
}

