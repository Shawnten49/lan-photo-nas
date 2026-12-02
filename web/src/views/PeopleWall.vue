<script setup lang="ts">
import {
  Check,
  EyeOff,
  GitMerge,
  LoaderCircle,
  Pencil,
  RefreshCw,
  ScanFace,
  Sparkles,
} from "lucide-vue-next";
import {
  computed,
  nextTick,
  onBeforeUnmount,
  onMounted,
  ref,
  watch,
} from "vue";
import { useRouter } from "vue-router";
import { useI18n } from "vue-i18n";
import { getApiErrorMessage } from "../api/client";
import {
  getFaceClusters,
  getFaceScanStatus,
  mergeFaceClusters,
  startFaceClustering,
  startFaceScan,
  updateFaceCluster,
} from "../api/faces";
import type { FaceCluster, FaceScanProgress } from "../api/types";
import FaceAvatar from "../components/FaceAvatar.vue";
import MergePeopleModal from "../components/MergePeopleModal.vue";
import PageHeader from "../components/PageHeader.vue";
import { useToast } from "../composables/useToast";

const router = useRouter();
const toast = useToast();
const { t } = useI18n();

const clusters = ref<FaceCluster[]>([]);
const loading = ref(false);
const error = ref("");
const includeHidden = ref(false);
const scanStatus = ref<FaceScanProgress | null>(null);
const statusError = ref("");
const pipelineRunning = ref(false);
const multiSelect = ref(false);
const selectedIds = ref<number[]>([]);
const mergeOpen = ref(false);
const merging = ref(false);
const editingId = ref<number | null>(null);
const editingName = ref("");
const savingRename = ref(false);
const renameInput = ref<HTMLInputElement | null>(null);

let pollTimer: number | undefined;
let active = true;

const selectedSet = computed(() => new Set(selectedIds.value));
const selectedClusters = computed(() =>
  clusters.value.filter((cluster) => selectedSet.value.has(cluster.id)),
);
const isScanning = computed(
  () =>
    scanStatus.value?.status === "queued" ||
    scanStatus.value?.status === "running",
);
const scanProgress = computed(() =>
  Math.max(0, Math.min(100, scanStatus.value?.progress_percent ?? 0)),
);
const scanSummary = computed(() => {
  const status = scanStatus.value;
  if (!status) return t("people.scanIdle");
  if (status.status === "queued") return t("people.scanQueued");
  if (status.status === "running") {
    return t("people.scanRunning", {
      processed: status.processed_items,
      total: status.total_items,
    });
  }
  if (status.status === "completed_with_errors") {
    return t("people.scanCompletedErrors", {
      success: status.succeeded_items,
      failed: status.failed_items,
    });
  }
  if (status.status === "failed") {
    return status.error_message || t("people.scanFailed");
  }
  if (status.status === "cancelled") return t("people.scanCancelled");
  if (status.pending_items === 0) return t("people.scanAllDone");
  return t("people.scanIdlePending", { count: status.pending_items });
});

async function loadClusters(showLoading = true): Promise<void> {
  if (showLoading) loading.value = true;
  error.value = "";
  try {
    clusters.value = await getFaceClusters(includeHidden.value);
  } catch (cause) {
    error.value = getApiErrorMessage(cause);
  } finally {
    if (showLoading) loading.value = false;
  }
}

async function refreshStatus(): Promise<void> {
  try {
    scanStatus.value = await getFaceScanStatus();
    statusError.value = "";
  } catch (cause) {
    statusError.value = getApiErrorMessage(cause);
  }
}

function delay(milliseconds: number): Promise<void> {
  return new Promise((resolve) => window.setTimeout(resolve, milliseconds));
}

async function waitForScan(): Promise<FaceScanProgress> {
  while (active) {
    const status = await getFaceScanStatus();
    scanStatus.value = status;
    if (
      status.status !== "queued" &&
      status.status !== "running"
    ) {
      return status;
    }
    await delay(1_500);
  }
  throw new Error("people_scan_page_closed");
}

async function scanAndCluster(): Promise<void> {
  if (pipelineRunning.value || isScanning.value) return;
  pipelineRunning.value = true;
  error.value = "";
  try {
    await startFaceScan();
    const finished = await waitForScan();
    if (finished.status === "failed" || finished.status === "cancelled") {
      throw new Error(
        finished.error_message || t("people.scanStoppedBeforeCluster"),
      );
    }
    const result = await startFaceClustering();
    toast.success(
      t("people.clusterComplete"),
      t("people.clusterCompleteBody", {
        created: result.clusters_created,
        matched: result.incremental_matches,
        remaining: result.remaining_unclustered,
      }),
    );
    await Promise.all([loadClusters(false), refreshStatus()]);
  } catch (cause) {
    error.value = getApiErrorMessage(cause);
    toast.error(t("people.processingFailed"), getApiErrorMessage(cause));
  } finally {
    pipelineRunning.value = false;
  }
}

function toggleMultiSelect(): void {
  multiSelect.value = !multiSelect.value;
  if (!multiSelect.value) selectedIds.value = [];
}

function selectCluster(cluster: FaceCluster): void {
  if (!multiSelect.value) {
    void router.push(`/people/${cluster.id}`);
    return;
  }
  if (selectedSet.value.has(cluster.id)) {
    selectedIds.value = selectedIds.value.filter(
      (id) => id !== cluster.id,
    );
  } else {
    selectedIds.value = [...selectedIds.value, cluster.id];
  }
}

function startRename(cluster: FaceCluster): void {
  if (multiSelect.value) return;
  editingId.value = cluster.id;
  editingName.value = cluster.name;
  void nextTick(() => {
    renameInput.value = document.querySelector<HTMLInputElement>(
      `[data-rename-id="${cluster.id}"]`,
    );
    renameInput.value?.focus();
    renameInput.value?.select();
  });
}

function cancelRename(): void {
  if (savingRename.value) return;
  editingId.value = null;
  editingName.value = "";
}

function handleRenameBlur(cluster: FaceCluster): void {
  if (editingId.value === cluster.id) {
    void saveRename(cluster);
  }
}

async function saveRename(cluster: FaceCluster): Promise<void> {
  if (savingRename.value) return;
  const name = editingName.value.trim();
  if (!name) {
    cancelRename();
    return;
  }
  if (name === cluster.name) {
    cancelRename();
    return;
  }
  savingRename.value = true;
  try {
    const updated = await updateFaceCluster(cluster.id, { name });
    const index = clusters.value.findIndex(
      (item) => item.id === cluster.id,
    );
    if (index >= 0) clusters.value[index] = updated;
    editingId.value = null;
    toast.success(t("people.renamed"));
  } catch (cause) {
    toast.error(t("people.renameFailed"), getApiErrorMessage(cause));
  } finally {
    savingRename.value = false;
  }
}

async function confirmMerge(targetClusterId: number): Promise<void> {
  if (merging.value || selectedIds.value.length < 2) return;
  merging.value = true;
  try {
    const sources = selectedIds.value.filter(
      (id) => id !== targetClusterId,
    );
    await mergeFaceClusters(sources, targetClusterId);
    mergeOpen.value = false;
    multiSelect.value = false;
    selectedIds.value = [];
    await loadClusters(false);
    toast.success(t("people.merged"));
  } catch (cause) {
    toast.error(t("people.mergeFailed"), getApiErrorMessage(cause));
  } finally {
    merging.value = false;
  }
}

watch(includeHidden, () => {
  selectedIds.value = [];
  void loadClusters();
});

onMounted(() => {
  void loadClusters();
  void refreshStatus();
  pollTimer = window.setInterval(() => {
    if (active) void refreshStatus();
  }, 4_000);
});

onBeforeUnmount(() => {
  active = false;
  if (pollTimer) window.clearInterval(pollTimer);
});
</script>

<template>
  <div class="mx-auto max-w-[1440px] px-4 pb-28 pt-7 sm:px-7 sm:pt-9 lg:px-10 lg:pt-12">
    <PageHeader
      eyebrow="LOCAL FACE AI"
      :title="t('people.title')"
      :description="t('people.description')"
    >
      <button
        class="primary-button min-w-52"
        :disabled="pipelineRunning || isScanning"
        @click="scanAndCluster"
      >
        <LoaderCircle
          v-if="pipelineRunning || isScanning"
          :size="16"
          class="animate-spin"
        />
        <ScanFace v-else :size="16" />
        {{
          pipelineRunning || isScanning
            ? t("people.processing")
            : t("people.scanAndCluster")
        }}
      </button>
    </PageHeader>

    <section class="panel mt-7 overflow-hidden p-5 sm:p-6">
      <div class="flex flex-col gap-5 xl:flex-row xl:items-center xl:justify-between">
        <div class="min-w-0 flex-1">
          <div class="flex flex-wrap items-center justify-between gap-2">
            <div class="flex items-center gap-2 text-sm font-bold">
              <Sparkles :size="16" class="text-moss-600" />
              {{ t("people.aiProgress") }}
            </div>
            <span class="text-xs font-semibold text-black/45">
              {{ scanProgress.toFixed(0) }}%
            </span>
          </div>
          <div class="mt-3 h-2 overflow-hidden rounded-full bg-black/[0.06]">
            <div
              class="h-full rounded-full bg-gradient-to-r from-moss-500 to-[#a8c780] transition-all duration-500"
              :style="{ width: `${scanProgress}%` }"
            />
          </div>
          <div class="mt-2 flex flex-wrap items-center justify-between gap-2 text-[11px] text-black/42">
            <span>{{ scanSummary }}</span>
            <span v-if="scanStatus?.providers.length">
              {{ scanStatus.providers[0].replace("ExecutionProvider", "") }}
            </span>
          </div>
          <p v-if="statusError" class="mt-2 text-xs text-amber-700">
            {{ statusError }}
          </p>
        </div>

        <div class="flex flex-wrap items-center gap-2">
          <button
            class="soft-button"
            :class="{ '!border-moss-500 !bg-moss-50 !text-moss-800': multiSelect }"
            @click="toggleMultiSelect"
          >
            <GitMerge :size="15" />
            {{ t("people.multiSelect") }}
          </button>
          <label class="flex cursor-pointer items-center gap-2 rounded-full border border-black/[0.07] bg-white px-3.5 py-2.5 text-xs font-semibold text-black/58">
            <input
              v-model="includeHidden"
              type="checkbox"
              class="h-4 w-4 accent-[#4f8464]"
            />
            <EyeOff :size="14" />
            {{ t("people.showHidden") }}
          </label>
          <button
            class="grid h-10 w-10 place-items-center rounded-full border border-black/[0.07] bg-white text-black/42 hover:text-ink"
            :aria-label="t('common.refresh')"
            @click="loadClusters()"
          >
            <RefreshCw :size="15" :class="{ 'animate-spin': loading }" />
          </button>
        </div>
      </div>
    </section>

    <div v-if="error" class="mt-5 rounded-2xl bg-red-50 px-4 py-3 text-sm text-red-700">
      {{ error }}
    </div>

    <section class="mt-8">
      <div v-if="loading" class="grid min-h-72 place-items-center">
        <LoaderCircle :size="30" class="animate-spin text-moss-600" />
      </div>
      <div
        v-else-if="clusters.length"
        class="grid grid-cols-2 gap-x-3 gap-y-7 sm:grid-cols-3 md:grid-cols-4 xl:grid-cols-6 2xl:grid-cols-7"
      >
        <article
          v-for="cluster in clusters"
          :key="cluster.id"
          class="group min-w-0 cursor-pointer text-center"
          role="button"
          tabindex="0"
          @click="selectCluster(cluster)"
          @keydown.enter.self="selectCluster(cluster)"
        >
          <div class="relative mx-auto w-fit">
            <FaceAvatar
              :src="cluster.cover_thumb_url"
              :avatar-src="cluster.avatar_url"
              :image-width="cluster.cover_width"
              :image-height="cluster.cover_height"
              :bbox="cluster"
              :size="124"
              :alt="cluster.name"
              class="shadow-[0_18px_38px_-20px_rgba(23,32,28,0.55)] ring-4 ring-white transition duration-300 group-hover:-translate-y-1 group-hover:shadow-[0_22px_44px_-18px_rgba(23,32,28,0.45)]"
              :class="{ 'opacity-60 grayscale': cluster.is_hidden }"
            />
            <span
              v-if="multiSelect"
              class="absolute -right-1 -top-1 grid h-8 w-8 place-items-center rounded-full border-[3px] border-canvas shadow-sm"
              :class="
                selectedSet.has(cluster.id)
                  ? 'bg-moss-600 text-white'
                  : 'bg-white text-transparent'
              "
            >
              <Check :size="14" :stroke-width="3" />
            </span>
            <span
              v-if="cluster.is_hidden"
              class="absolute -bottom-1 left-1/2 flex -translate-x-1/2 items-center gap-1 rounded-full bg-ink px-2 py-1 text-[9px] font-bold text-white shadow-sm"
            >
              <EyeOff :size="9" />
              {{ t("people.hidden") }}
            </span>
          </div>

          <div class="mt-3 flex items-center justify-center gap-1.5">
            <input
              v-if="editingId === cluster.id"
              v-model="editingName"
              type="text"
              maxlength="128"
              :data-rename-id="cluster.id"
              class="w-[min(150px,100%)] rounded-lg border border-moss-400 bg-white px-2 py-1 text-center text-sm font-bold outline-none ring-2 ring-moss-500/10"
              @click.stop
              @keydown.enter.prevent.stop="saveRename(cluster)"
              @keydown.esc.prevent.stop="cancelRename"
              @blur="handleRenameBlur(cluster)"
            />
            <button
              v-else
              type="button"
              class="max-w-full truncate text-sm font-bold text-ink/82 hover:text-ink"
              :title="t('people.clickToRename')"
              @click.stop="startRename(cluster)"
            >
              {{ cluster.name }}
            </button>
            <Pencil
              v-if="editingId !== cluster.id && !multiSelect"
              :size="11"
              class="shrink-0 text-black/20 opacity-0 transition group-hover:opacity-100"
            />
          </div>
          <p class="mt-1 text-[11px] font-semibold text-black/35">
            {{ t("people.photoCount", { count: cluster.face_count }) }}
          </p>
        </article>
      </div>
      <div v-else class="panel grid min-h-72 place-items-center px-6 text-center">
        <div>
          <ScanFace :size="36" class="mx-auto text-black/18" />
          <p class="mt-4 text-base font-bold">{{ t("people.emptyTitle") }}</p>
          <p class="mx-auto mt-2 max-w-md text-xs leading-relaxed text-black/38">
            {{ t("people.emptyBody") }}
          </p>
          <button class="primary-button mt-5" :disabled="pipelineRunning || isScanning" @click="scanAndCluster">
            <ScanFace :size="15" />
            {{ t("people.scanAndCluster") }}
          </button>
        </div>
      </div>
    </section>

    <Transition name="modal">
      <div
        v-if="multiSelect && selectedIds.length"
        class="fixed inset-x-3 bottom-4 z-[70] mx-auto flex max-w-xl items-center gap-3 rounded-[22px] border border-white/10 bg-[#17201c]/94 p-3 text-white shadow-float backdrop-blur-xl sm:bottom-6 sm:px-4"
      >
        <div class="grid h-10 w-10 place-items-center rounded-full bg-white/10">
          <GitMerge :size="18" />
        </div>
        <div class="min-w-0 flex-1">
          <p class="text-xs font-bold">{{ t("people.selectedCount", { count: selectedIds.length }) }}</p>
          <p class="mt-0.5 text-[10px] text-white/42">
            {{ selectedIds.length < 2 ? t("people.selectAtLeastTwo") : t("people.readyToMerge") }}
          </p>
        </div>
        <button
          class="inline-flex items-center gap-1.5 rounded-full bg-[#d9b45d] px-4 py-2.5 text-xs font-bold text-[#2e2a1b] disabled:opacity-40"
          :disabled="selectedIds.length < 2"
          @click="mergeOpen = true"
        >
          <GitMerge :size="14" />
          {{ t("people.mergeSelected") }}
        </button>
      </div>
    </Transition>

    <MergePeopleModal
      :open="mergeOpen"
      :clusters="selectedClusters"
      :busy="merging"
      @close="mergeOpen = false"
      @confirm="confirmMerge"
    />
  </div>
</template>
