<script setup lang="ts">
import {
  ArrowLeft,
  Camera,
  Check,
  Eye,
  EyeOff,
  LoaderCircle,
  Pencil,
  RefreshCw,
  ScanSearch,
  Scissors,
  UserMinus,
} from "lucide-vue-next";
import {
  computed,
  nextTick,
  onBeforeUnmount,
  onMounted,
  ref,
  watch,
} from "vue";
import { useRoute, useRouter } from "vue-router";
import { useI18n } from "vue-i18n";
import { getApiErrorMessage } from "../api/client";
import {
  detachFaceClusterItems,
  getFaceClusterMedia,
  getFaceClusters,
  updateFaceCluster,
} from "../api/faces";
import type {
  FaceCluster,
  MediaItem,
  PersonMediaItem,
} from "../api/types";
import FaceAvatar from "../components/FaceAvatar.vue";
import MediaPreview from "../components/MediaPreview.vue";
import PersonPhotoCard from "../components/PersonPhotoCard.vue";
import { useToast } from "../composables/useToast";
import {
  formatMediaDate,
  formatNumber,
  groupKey,
  groupLabel,
} from "../utils/format";

interface PersonMediaGroup {
  key: string;
  label: string;
  items: PersonMediaItem[];
}

const route = useRoute();
const router = useRouter();
const toast = useToast();
const { t } = useI18n();

const cluster = ref<FaceCluster | null>(null);
const mediaItems = ref<PersonMediaItem[]>([]);
const total = ref(0);
const page = ref(0);
const totalPages = ref(0);
const loading = ref(true);
const loadingMore = ref(false);
const error = ref("");
const preview = ref<MediaItem | null>(null);
const correctionMode = ref(false);
const selectedMediaIds = ref<number[]>([]);
const updating = ref(false);
const editingName = ref(false);
const nameDraft = ref("");
const nameInput = ref<HTMLInputElement | null>(null);

const clusterId = computed(() => Number(route.params.clusterId));
const selectedIdSet = computed(() => new Set(selectedMediaIds.value));
const selectedMedia = computed(() =>
  mediaItems.value.filter((item) =>
    selectedIdSet.value.has(item.id),
  ),
);
const selectedFaceIds = computed(() =>
  Array.from(
    new Set(selectedMedia.value.flatMap((item) => item.face_ids)),
  ),
);
const canSetCover = computed(
  () => selectedMedia.value.length === 1 && selectedFaceIds.value.length > 0,
);
const groups = computed<PersonMediaGroup[]>(() => {
  const grouped = new Map<string, PersonMediaItem[]>();
  for (const item of mediaItems.value) {
    const key = groupKey(item.taken_at, "day");
    const bucket = grouped.get(key);
    if (bucket) bucket.push(item);
    else grouped.set(key, [item]);
  }
  return Array.from(grouped.entries())
    .sort(([left], [right]) => right.localeCompare(left))
    .map(([key, items]) => ({
      key,
      label: groupLabel(items[0].taken_at, "day"),
      items,
    }));
});

async function loadPerson(): Promise<void> {
  loading.value = true;
  error.value = "";
  try {
    const allClusters = await getFaceClusters(true);
    cluster.value =
      allClusters.find((item) => item.id === clusterId.value) ?? null;
    if (!cluster.value) {
      return;
    }
    nameDraft.value = cluster.value.name;
    await loadMedia(true);
  } catch (cause) {
    error.value = getApiErrorMessage(cause);
  } finally {
    loading.value = false;
  }
}

async function loadMedia(reset = false): Promise<void> {
  if (!cluster.value) return;
  if (
    !reset &&
    (loadingMore.value ||
      (totalPages.value > 0 && page.value >= totalPages.value))
  ) {
    return;
  }
  if (!reset) loadingMore.value = true;
  const nextPage = reset ? 1 : page.value + 1;
  try {
    const response = await getFaceClusterMedia(
      cluster.value.id,
      nextPage,
      80,
    );
    if (reset) mediaItems.value = response.items;
    else mediaItems.value.push(...response.items);
    total.value = response.total;
    page.value = response.page;
    totalPages.value = response.total_pages;
  } catch (cause) {
    toast.error(t("people.loadPhotosFailed"), getApiErrorMessage(cause));
  } finally {
    loadingMore.value = false;
  }
}

function toggleCorrectionMode(): void {
  correctionMode.value = !correctionMode.value;
  selectedMediaIds.value = [];
}

function activateMedia(item: PersonMediaItem): void {
  if (!correctionMode.value) {
    preview.value = item;
    return;
  }
  if (selectedIdSet.value.has(item.id)) {
    selectedMediaIds.value = selectedMediaIds.value.filter(
      (id) => id !== item.id,
    );
  } else {
    selectedMediaIds.value = [...selectedMediaIds.value, item.id];
  }
}

function startRename(): void {
  if (!cluster.value || updating.value) return;
  editingName.value = true;
  nameDraft.value = cluster.value.name;
  void nextTick(() => {
    nameInput.value?.focus();
    nameInput.value?.select();
  });
}

function cancelRename(): void {
  if (updating.value) return;
  editingName.value = false;
  nameDraft.value = cluster.value?.name ?? "";
}

function handleNameBlur(): void {
  if (editingName.value) void saveName();
}

async function saveName(): Promise<void> {
  if (!cluster.value || updating.value) return;
  const name = nameDraft.value.trim();
  if (!name) {
    cancelRename();
    return;
  }
  if (name === cluster.value.name) {
    editingName.value = false;
    return;
  }
  updating.value = true;
  try {
    cluster.value = await updateFaceCluster(cluster.value.id, { name });
    editingName.value = false;
    toast.success(t("people.renamed"));
  } catch (cause) {
    toast.error(t("people.renameFailed"), getApiErrorMessage(cause));
  } finally {
    updating.value = false;
  }
}

async function toggleHidden(): Promise<void> {
  if (!cluster.value || updating.value) return;
  updating.value = true;
  try {
    cluster.value = await updateFaceCluster(cluster.value.id, {
      is_hidden: !cluster.value.is_hidden,
    });
    toast.success(
      cluster.value.is_hidden
        ? t("people.personHidden")
        : t("people.personVisible"),
    );
  } catch (cause) {
    toast.error(t("people.updateFailed"), getApiErrorMessage(cause));
  } finally {
    updating.value = false;
  }
}

async function setCoverFromSelection(): Promise<void> {
  if (!cluster.value || !canSetCover.value) return;
  const media = selectedMedia.value[0];
  const coverFace = [...media.faces].sort(
    (left, right) => right.det_score - left.det_score,
  )[0];
  if (!coverFace) return;
  updating.value = true;
  try {
    cluster.value = await updateFaceCluster(cluster.value.id, {
      cover_face_id: coverFace.id,
    });
    selectedMediaIds.value = [];
    toast.success(t("people.coverUpdated"));
  } catch (cause) {
    toast.error(t("people.updateFailed"), getApiErrorMessage(cause));
  } finally {
    updating.value = false;
  }
}

async function detachSelection(
  action: "new_cluster" | "ignore",
): Promise<void> {
  if (!cluster.value || !selectedFaceIds.value.length || updating.value) {
    return;
  }
  if (
    action === "ignore" &&
    !window.confirm(t("people.ignoreConfirm"))
  ) {
    return;
  }
  updating.value = true;
  try {
    const result = await detachFaceClusterItems(
      cluster.value.id,
      selectedFaceIds.value,
      action,
    );
    selectedMediaIds.value = [];
    correctionMode.value = false;
    toast.success(
      action === "ignore"
        ? t("people.ignoredFaces", { count: result.affected_faces })
        : t("people.detachedFaces", { count: result.affected_faces }),
    );
    if (!result.original_cluster) {
      await router.replace("/people");
      return;
    }
    cluster.value = result.original_cluster;
    await loadMedia(true);
  } catch (cause) {
    toast.error(t("people.detachFailed"), getApiErrorMessage(cause));
  } finally {
    updating.value = false;
  }
}

watch(clusterId, () => {
  selectedMediaIds.value = [];
  correctionMode.value = false;
  void loadPerson();
});

onMounted(() => {
  void loadPerson();
});

onBeforeUnmount(() => {
  document.body.style.overflow = "";
});
</script>

<template>
  <div class="mx-auto max-w-[1440px] px-4 pb-32 pt-5 sm:px-7 sm:pt-8 lg:px-10 lg:pt-10">
    <button
      class="inline-flex items-center gap-2 rounded-full bg-white px-4 py-2 text-xs font-semibold text-black/48 shadow-sm transition hover:text-ink"
      @click="router.push('/people')"
    >
      <ArrowLeft :size="15" />
      {{ t("people.backToWall") }}
    </button>

    <div v-if="loading" class="grid min-h-96 place-items-center">
      <LoaderCircle :size="32" class="animate-spin text-moss-600" />
    </div>

    <div
      v-else-if="error || !cluster"
      class="panel mx-auto mt-8 grid min-h-64 max-w-xl place-items-center px-6 text-center"
    >
      <div>
        <ScanSearch :size="34" class="mx-auto text-black/18" />
        <p class="mt-4 text-base font-bold">{{ error || t("people.personNotFound") }}</p>
        <button class="primary-button mt-4" @click="router.push('/people')">
          {{ t("people.backToWall") }}
        </button>
      </div>
    </div>

    <template v-else>
      <section class="panel mt-5 overflow-hidden">
        <div class="relative bg-[#17201c] px-5 py-7 text-white sm:px-8 sm:py-9">
          <div class="pointer-events-none absolute -right-20 -top-32 h-80 w-80 rounded-full border-[55px] border-white/[0.035]" />
          <div class="relative flex flex-col items-center gap-6 text-center sm:flex-row sm:text-left">
            <FaceAvatar
              :src="cluster.cover_thumb_url"
              :avatar-src="cluster.avatar_url"
              :image-width="cluster.cover_width"
              :image-height="cluster.cover_height"
              :bbox="cluster"
              :size="150"
              :alt="cluster.name"
              class="shadow-[0_22px_56px_-18px_rgba(0,0,0,0.72)] ring-[5px] ring-white/12"
            />
            <div class="min-w-0 flex-1">
              <p class="text-[10px] font-bold uppercase tracking-[0.22em] text-white/34">
                {{ t("people.personAlbum") }}
              </p>
              <div class="mt-2 flex min-w-0 items-center justify-center gap-2 sm:justify-start">
                <input
                  v-if="editingName"
                  ref="nameInput"
                  v-model="nameDraft"
                  class="min-w-0 max-w-md rounded-xl border border-white/20 bg-white/10 px-3 py-2 text-2xl font-bold text-white outline-none ring-2 ring-white/10 sm:text-3xl"
                  maxlength="128"
                  @keydown.enter.prevent="saveName"
                  @keydown.esc.prevent="cancelRename"
                  @blur="handleNameBlur"
                />
                <button
                  v-else
                  class="min-w-0 truncate text-3xl font-bold tracking-[-0.045em] sm:text-4xl"
                  :title="t('people.clickToRename')"
                  @click="startRename"
                >
                  {{ cluster.name }}
                </button>
                <button
                  v-if="!editingName"
                  class="shrink-0 rounded-full p-2 text-white/35 hover:bg-white/10 hover:text-white"
                  :aria-label="t('people.rename')"
                  @click="startRename"
                >
                  <Pencil :size="15" />
                </button>
              </div>
              <p class="mt-2 text-xs text-white/44">
                {{ t("people.photoCount", { count: formatNumber(total) }) }}
                <span v-if="cluster.is_hidden"> · {{ t("people.hidden") }}</span>
              </p>
            </div>
            <div class="flex flex-wrap items-center justify-center gap-2 sm:self-start">
              <button
                class="inline-flex items-center gap-2 rounded-full border border-white/12 bg-white/[0.08] px-4 py-2.5 text-xs font-semibold text-white/72 transition hover:bg-white/[0.14] hover:text-white"
                :disabled="updating"
                @click="toggleHidden"
              >
                <Eye v-if="cluster.is_hidden" :size="14" />
                <EyeOff v-else :size="14" />
                {{ cluster.is_hidden ? t("people.showPerson") : t("people.hidePerson") }}
              </button>
            </div>
          </div>
        </div>

        <div class="flex flex-col gap-3 px-5 py-4 sm:flex-row sm:items-center sm:justify-between sm:px-7">
          <div>
            <p class="text-sm font-bold">{{ t("people.timelineTitle") }}</p>
            <p class="mt-1 text-[11px] text-black/38">
              {{ correctionMode ? t("people.correctionHint") : t("people.timelineHint") }}
            </p>
          </div>
          <div class="flex items-center gap-2">
            <button
              class="soft-button"
              :class="{ '!border-moss-500 !bg-moss-50 !text-moss-800': correctionMode }"
              @click="toggleCorrectionMode"
            >
              <Check :size="14" />
              {{ correctionMode ? t("people.exitCorrection") : t("people.correctionMode") }}
            </button>
            <button
              class="grid h-10 w-10 place-items-center rounded-full border border-black/[0.07] bg-white text-black/42 hover:text-ink"
              :aria-label="t('common.refresh')"
              @click="loadMedia(true)"
            >
              <RefreshCw :size="15" />
            </button>
          </div>
        </div>
      </section>

      <div v-if="groups.length" class="mt-8 space-y-9">
        <section v-for="group in groups" :key="group.key">
          <div class="mb-3 flex items-end justify-between">
            <div>
              <h2 class="text-lg font-bold tracking-tight">{{ group.label }}</h2>
              <p class="mt-1 text-[10px] font-semibold uppercase tracking-[0.16em] text-black/28">
                {{ t("people.photosInDay", { count: group.items.length }) }}
              </p>
            </div>
            <time class="text-[10px] text-black/28">
              {{ formatMediaDate(group.items[0].taken_at) }}
            </time>
          </div>
          <div class="grid grid-cols-2 gap-2.5 sm:grid-cols-3 md:grid-cols-4 xl:grid-cols-5 2xl:grid-cols-6">
            <PersonPhotoCard
              v-for="item in group.items"
              :key="item.id"
              :media="item"
              :selection-mode="correctionMode"
              :selected="selectedIdSet.has(item.id)"
              @select="activateMedia"
              @open="activateMedia"
            />
          </div>
        </section>
      </div>
      <div v-else class="panel mt-8 grid min-h-64 place-items-center px-6 text-center">
        <div>
          <Camera :size="32" class="mx-auto text-black/18" />
          <p class="mt-3 text-sm font-bold">{{ t("people.noPhotos") }}</p>
          <p class="mt-1 text-xs text-black/35">{{ t("people.noPhotosHint") }}</p>
        </div>
      </div>

      <div v-if="page < totalPages" class="mt-7 flex justify-center">
        <button class="soft-button" :disabled="loadingMore" @click="loadMedia()">
          <LoaderCircle v-if="loadingMore" :size="15" class="animate-spin" />
          {{ loadingMore ? t("common.loading") : t("people.loadMore") }}
        </button>
      </div>
    </template>

    <Transition name="modal">
      <div
        v-if="correctionMode && selectedMediaIds.length"
        class="fixed inset-x-3 bottom-4 z-[70] mx-auto flex max-w-5xl flex-col gap-3 rounded-[24px] border border-white/10 bg-[#17201c]/95 p-3 text-white shadow-float backdrop-blur-xl sm:bottom-6 sm:flex-row sm:items-center sm:px-4"
      >
        <div class="min-w-0 flex-1 px-1">
          <p class="text-xs font-bold">
            {{ t("people.selectedPhotos", { count: selectedMediaIds.length }) }}
          </p>
          <p class="mt-0.5 text-[10px] text-white/40">
            {{ t("people.selectedFaces", { count: selectedFaceIds.length }) }}
          </p>
        </div>
        <div class="grid grid-cols-3 gap-2">
          <button
            class="inline-flex items-center justify-center gap-1.5 rounded-full bg-white/10 px-3 py-2.5 text-[11px] font-bold text-white disabled:opacity-30 sm:px-4"
            :disabled="!canSetCover || updating"
            @click="setCoverFromSelection"
          >
            <Camera :size="13" />
            {{ t("people.setCover") }}
          </button>
          <button
            class="inline-flex items-center justify-center gap-1.5 rounded-full bg-white/10 px-3 py-2.5 text-[11px] font-bold text-white disabled:opacity-30 sm:px-4"
            :disabled="updating"
            @click="detachSelection('new_cluster')"
          >
            <Scissors :size="13" />
            {{ t("people.splitNew") }}
          </button>
          <button
            class="inline-flex items-center justify-center gap-1.5 rounded-full bg-[#d9b45d] px-3 py-2.5 text-[11px] font-bold text-[#2e2a1b] disabled:opacity-30 sm:px-4"
            :disabled="updating"
            @click="detachSelection('ignore')"
          >
            <UserMinus :size="13" />
            {{ t("people.ignoreFaces") }}
          </button>
        </div>
      </div>
    </Transition>

    <MediaPreview :media="preview" @close="preview = null" />
  </div>
</template>
