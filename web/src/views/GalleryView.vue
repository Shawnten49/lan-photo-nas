<script setup lang="ts">
import {
  ArrowLeft,
  CalendarDays,
  Check,
  CheckSquare,
  Folder,
  FolderOpen,
  HardDrive,
  Image as ImageIcon,
  Laptop,
  LayoutGrid,
  LoaderCircle,
  MoveRight,
  RefreshCw,
  Users,
  X,
} from "lucide-vue-next";
import {
  computed,
  onBeforeUnmount,
  onMounted,
  reactive,
  ref,
  watch,
} from "vue";
import { useI18n } from "vue-i18n";
import { assetUrl, getApiErrorMessage } from "../api/client";
import { listFamilyUsers } from "../api/auth";
import { getAllTimeline, getMediaFolders, getTimeline } from "../api/media";
import type {
  AdminJob,
  FamilyUser,
  MediaFolderSummary,
  MediaItem,
  StorageFilter,
} from "../api/types";
import DiskRegisterModal from "../components/DiskRegisterModal.vue";
import MediaCard from "../components/MediaCard.vue";
import MediaPreview from "../components/MediaPreview.vue";
import MigrationModal from "../components/MigrationModal.vue";
import PageHeader from "../components/PageHeader.vue";
import { useToast } from "../composables/useToast";
import { useNasStore } from "../stores/nas";
import { useAuthStore } from "../stores/auth";
import {
  formatBytes,
  formatNumber,
  groupDateParts,
  groupKey,
  groupLabel,
} from "../utils/format";

type GroupMode = "day" | "month";
type GalleryMode = "timeline" | "folders";
interface MediaGroup {
  key: string;
  label: string;
  items: MediaItem[];
  bytes: number;
}

const store = useNasStore();
const auth = useAuthStore();
const toast = useToast();
const { t } = useI18n();
const groupMode = ref<GroupMode>("day");
const galleryMode = ref<GalleryMode>("timeline");
const storageFilter = ref<StorageFilter>("all");
const memberFilter = ref<number | "all">("all");
const members = ref<FamilyUser[]>([]);
const items = ref<MediaItem[]>([]);
const total = ref(0);
const currentPage = ref(0);
const totalPages = ref(0);
const loading = ref(false);
const loadingMore = ref(false);
const error = ref("");
const selectionMode = ref(false);
const selectedMap = reactive(new Map<number, MediaItem>());
const selectedItems = computed(() => Array.from(selectedMap.values()));
const selectedMacItems = computed(() =>
  selectedItems.value.filter((item) => item.storage_type === "mac_local"),
);
const selectedBytes = computed(() =>
  selectedMacItems.value.reduce((sum, item) => sum + item.file_size, 0),
);
const preview = ref<MediaItem | null>(null);
const migrationOpen = ref(false);
const migrationFolder = ref<string | null>(null);
const migrationFolderUserId = ref<number | null>(null);
const folderMigrationItems = ref<MediaItem[]>([]);
const registerOpen = ref(false);
const groupSelecting = ref("");
const pageRoot = ref<HTMLElement | null>(null);
let requestGeneration = 0;
const folders = ref<MediaFolderSummary[]>([]);
const foldersLoading = ref(false);
const foldersError = ref("");
const selectedFolder = ref("");
const selectedFolderUserId = ref<number | null>(null);
const folderItems = ref<MediaItem[]>([]);
const folderDetailLoading = ref(false);

const migrationItems = computed(() =>
  migrationFolder.value ? folderMigrationItems.value : selectedItems.value,
);
const selectedMemberId = computed(() =>
  auth.state.user?.is_admin && memberFilter.value !== "all"
    ? memberFilter.value
    : auth.state.user?.is_admin
      ? undefined
      : auth.state.user?.id,
);
const migrationUserId = computed(() => {
  if (migrationFolderUserId.value) return migrationFolderUserId.value;
  const ownerIds = [...new Set(migrationItems.value.map((item) => item.user_id))];
  return ownerIds.length === 1 ? ownerIds[0] : selectedMemberId.value;
});
const selectedFolderSummary = computed(() =>
  folders.value.find(
    (folder) =>
      folder.folder_name === selectedFolder.value &&
      folder.user_id === selectedFolderUserId.value,
  ),
);

const itemIndex = computed(
  () => new Map(items.value.map((item) => [item.id, item])),
);

const groups = computed<MediaGroup[]>(() => {
  const grouped = new Map<string, MediaItem[]>();
  for (const item of items.value) {
    const key = groupKey(item.taken_at, groupMode.value);
    const bucket = grouped.get(key);
    if (bucket) bucket.push(item);
    else grouped.set(key, [item]);
  }
  return Array.from(grouped.entries())
    .sort(([left], [right]) => right.localeCompare(left))
    .map(([key, groupItems]) => ({
      key,
      label: groupLabel(groupItems[0].taken_at, groupMode.value),
      items: groupItems,
      bytes: groupItems.reduce((sum, item) => sum + item.file_size, 0),
    }));
});

const filterOptions = computed<
  { value: StorageFilter; label: string; icon: typeof LayoutGrid }[]
>(() => [
  { value: "all", label: t("common.all"), icon: LayoutGrid },
  { value: "mac_local", label: t("viewer.localComputer"), icon: Laptop },
  { value: "external_disk", label: t("viewer.mobileDisk"), icon: HardDrive },
]);

async function loadPage(reset = false): Promise<void> {
  if (reset) {
    currentPage.value = 0;
    totalPages.value = 0;
  } else if (
    loadingMore.value ||
    (totalPages.value > 0 && currentPage.value >= totalPages.value)
  ) {
    return;
  }

  const generation = ++requestGeneration;
  const nextPage = reset ? 1 : currentPage.value + 1;
  if (reset) loading.value = true;
  else loadingMore.value = true;
  error.value = "";
  try {
    const response = await getTimeline({
      page: nextPage,
      page_size: 80,
      storage_type: storageFilter.value,
      user_id: selectedMemberId.value,
    });
    if (generation !== requestGeneration) return;
    if (reset) items.value = response.items;
    else items.value.push(...response.items);
    total.value = response.total;
    currentPage.value = response.page;
    totalPages.value = response.total_pages;
  } catch (cause) {
    if (generation !== requestGeneration) return;
    error.value = getApiErrorMessage(cause);
  } finally {
    if (generation === requestGeneration) {
      loading.value = false;
      loadingMore.value = false;
    }
  }
}

function toggleSelectionMode(): void {
  selectionMode.value = !selectionMode.value;
  if (!selectionMode.value) selectedMap.clear();
}

function toggleMedia(media: MediaItem): void {
  if (selectedMap.has(media.id)) selectedMap.delete(media.id);
  else selectedMap.set(media.id, media);
}

function clearSelection(): void {
  selectedMap.clear();
}

async function toggleWholeGroup(group: MediaGroup): Promise<void> {
  const loadedAllSelected = group.items.every((item) => selectedMap.has(item.id));
  if (!loadedAllSelected) selectionMode.value = true;
  groupSelecting.value = group.key;
  try {
    const parts = groupDateParts(group.key, groupMode.value);
    const all = await getAllTimeline({
      year: parts.year,
      month: parts.month,
      ...(parts.day ? { day: parts.day } : {}),
      storage_type: storageFilter.value,
      user_id: selectedMemberId.value,
    });
    if (loadedAllSelected) {
      for (const item of all) selectedMap.delete(item.id);
    } else {
      for (const item of all) selectedMap.set(item.id, item);
      toast.info(
        groupMode.value === "month" ? t("gallery.selectedMonth") : t("gallery.selectedGroup"),
        t("gallery.selectionAdded", { count: formatNumber(all.length) }),
      );
    }
  } catch (cause) {
    toast.error(t("gallery.selectionFailed"), getApiErrorMessage(cause));
  } finally {
    groupSelecting.value = "";
  }
}

async function openMigration(): Promise<void> {
  migrationFolder.value = null;
  folderMigrationItems.value = [];
  await store.loadDisks();
  if (!selectedMacItems.value.length) {
    toast.info(t("gallery.noMigratable"), t("gallery.noMigratableSelected"));
    return;
  }
  if (!store.state.disks.some((disk) => disk.is_online)) {
    toast.info(t("gallery.noOnlineDisk"), t("gallery.connectDiskFirst"));
    registerOpen.value = true;
    return;
  }
  migrationOpen.value = true;
}

async function loadFolders(): Promise<void> {
  foldersLoading.value = true;
  foldersError.value = "";
  try {
    folders.value = await getMediaFolders(selectedMemberId.value);
  } catch (cause) {
    foldersError.value = getApiErrorMessage(cause);
  } finally {
    foldersLoading.value = false;
  }
}

async function openFolder(folder: MediaFolderSummary): Promise<void> {
  selectedFolder.value = folder.folder_name;
  selectedFolderUserId.value = folder.user_id;
  folderDetailLoading.value = true;
  folderItems.value = [];
  try {
    folderItems.value = await getAllTimeline(
      {
        folder_name: folder.folder_name,
        user_id: folder.user_id,
      },
      50_000,
    );
  } catch (cause) {
    toast.error(t("gallery.folderLoadFailed"), getApiErrorMessage(cause));
  } finally {
    folderDetailLoading.value = false;
  }
}

async function openFolderMigration(folder: MediaFolderSummary): Promise<void> {
  await store.loadDisks();
  if (folder.mac_local_count === 0) {
    toast.info(t("gallery.noLocalFiles"), t("gallery.noLocalFilesBody"));
    return;
  }
  if (!store.state.disks.some((disk) => disk.is_online)) {
    toast.info(t("gallery.noOnlineDisk"), t("gallery.connectDiskFirst"));
    registerOpen.value = true;
    return;
  }
  try {
    const all = await getAllTimeline(
      {
        folder_name: folder.folder_name,
        user_id: folder.user_id,
      },
      50_000,
    );
    folderMigrationItems.value = all.filter(
      (item) => item.storage_type === "mac_local",
    );
    if (!folderMigrationItems.value.length) {
      toast.info(t("gallery.noMigratable"), t("gallery.localFilesGone"));
      return;
    }
    migrationFolder.value = folder.folder_name;
    migrationFolderUserId.value = folder.user_id;
    migrationOpen.value = true;
  } catch (cause) {
    toast.error(t("gallery.folderReadFailed"), getApiErrorMessage(cause));
  }
}

async function migrateCurrentFolder(): Promise<void> {
  const folder = folders.value.find(
    (item) =>
      item.folder_name === selectedFolder.value &&
      item.user_id === selectedFolderUserId.value,
  );
  if (folder) await openFolderMigration(folder);
}

async function onMigrationFinished(job: AdminJob): Promise<void> {
  const folderName = migrationFolder.value;
  const folderOwnerId = migrationFolderUserId.value;
  await Promise.all([
    store.loadStats(selectedMemberId.value),
    store.loadDisks(),
    loadPage(true),
    loadFolders(),
  ]);
  if (folderName && selectedFolder.value === folderName) {
    const folder = folders.value.find(
      (item) =>
        item.folder_name === folderName &&
        item.user_id === folderOwnerId,
    );
    if (folder) await openFolder(folder);
  }
  selectedMap.clear();
  migrationFolder.value = null;
  migrationFolderUserId.value = null;
  folderMigrationItems.value = [];
  if (job.status === "completed") {
    toast.success(
      t("gallery.migrationComplete"),
      t("gallery.migratedCount", { count: job.succeeded_items }),
    );
  } else if (job.status === "completed_with_errors") {
    toast.info(
      t("gallery.migrationPartial"),
      t("gallery.migrationSuccessCount", {
        succeeded: job.succeeded_items,
        failed: job.failed_items,
      }),
    );
  } else {
    toast.error(
      t("gallery.migrationFailed"),
      job.error_message ?? t("gallery.migrationFailedHint"),
    );
  }
}

async function onDiskRegistered(): Promise<void> {
  await store.loadDisks();
}

const marquee = reactive({
  active: false,
  left: 0,
  top: 0,
  width: 0,
  height: 0,
});
let dragOrigin: { x: number; y: number } | null = null;

function startMarquee(event: PointerEvent): void {
  if (!selectionMode.value || event.button !== 0) return;
  const target = event.target as HTMLElement;
  if (target.closest("[data-media-card], button, a, input, label")) return;
  dragOrigin = { x: event.clientX, y: event.clientY };
  window.addEventListener("pointermove", moveMarquee);
  window.addEventListener("pointerup", endMarquee, { once: true });
}

function moveMarquee(event: PointerEvent): void {
  if (!dragOrigin || !pageRoot.value) return;
  if (
    !marquee.active &&
    Math.hypot(event.clientX - dragOrigin.x, event.clientY - dragOrigin.y) < 6
  ) {
    return;
  }
  marquee.active = true;
  const surface = pageRoot.value.getBoundingClientRect();
  const minX = Math.min(dragOrigin.x, event.clientX);
  const maxX = Math.max(dragOrigin.x, event.clientX);
  const minY = Math.min(dragOrigin.y, event.clientY);
  const maxY = Math.max(dragOrigin.y, event.clientY);
  marquee.left = minX - surface.left;
  marquee.top = minY - surface.top;
  marquee.width = maxX - minX;
  marquee.height = maxY - minY;

  const cards = pageRoot.value.querySelectorAll<HTMLElement>("[data-media-card]");
  for (const card of cards) {
    const rect = card.getBoundingClientRect();
    if (
      rect.right >= minX &&
      rect.left <= maxX &&
      rect.bottom >= minY &&
      rect.top <= maxY
    ) {
      const id = Number(card.dataset.mediaCard);
      const media = itemIndex.value.get(id);
      if (media) selectedMap.set(id, media);
    }
  }
}

function endMarquee(): void {
  dragOrigin = null;
  marquee.active = false;
  window.removeEventListener("pointermove", moveMarquee);
}

watch(storageFilter, () => {
  selectedMap.clear();
  void loadPage(true);
});

watch(memberFilter, () => {
  selectedMap.clear();
  selectedFolder.value = "";
  selectedFolderUserId.value = null;
  void Promise.all([loadPage(true), loadFolders(), store.loadStats(selectedMemberId.value)]);
});

watch(galleryMode, (mode) => {
  selectedMap.clear();
  selectionMode.value = false;
  selectedFolder.value = "";
  selectedFolderUserId.value = null;
  if (mode === "folders") void loadFolders();
});

onMounted(() => {
  const membersPromise = auth.state.user?.is_admin
    ? listFamilyUsers()
        .then((result) => {
          members.value = result;
        })
        .catch(() => {
          members.value = [];
        })
    : Promise.resolve();
  void Promise.all([
    membersPromise,
    store.loadDisks(),
    loadPage(true),
    loadFolders(),
  ]);
});

onBeforeUnmount(() => {
  window.removeEventListener("pointermove", moveMarquee);
  window.removeEventListener("pointerup", endMarquee);
});
</script>

<template>
  <div class="mx-auto max-w-[1680px] px-4 pb-32 pt-7 sm:px-7 sm:pt-9 lg:px-10 lg:pt-12">
    <PageHeader
      :eyebrow="galleryMode === 'timeline' ? t('gallery.eyebrowTimeline') : t('gallery.eyebrowFolders')"
      :title="galleryMode === 'timeline' ? t('nav.timeline') : t('nav.folders')"
      :description="
        galleryMode === 'timeline'
          ? t('gallery.timelineDescription')
          : t('gallery.foldersDescription')
      "
    >
      <button
        v-if="galleryMode === 'timeline'"
        class="soft-button"
        :class="{ '!border-moss-500 !bg-moss-50 !text-moss-700': selectionMode }"
        @click="toggleSelectionMode"
      >
        <CheckSquare :size="15" />
        {{ selectionMode ? t("gallery.selectionOn") : t("gallery.selectionOff") }}
      </button>
      <button
        class="soft-button"
        :disabled="loading || foldersLoading"
        @click="galleryMode === 'timeline' ? loadPage(true) : loadFolders()"
      >
        <RefreshCw
          :size="15"
          :class="{ 'animate-spin': loading || foldersLoading }"
        />
        {{ t("common.refresh") }}
      </button>
    </PageHeader>

    <section class="panel mt-7 flex flex-col gap-4 p-3 sm:p-4">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div class="flex flex-wrap items-center gap-2">
          <div class="segmented">
            <button
              :class="{ 'is-active': galleryMode === 'timeline' }"
              @click="galleryMode = 'timeline'"
            >
              {{ t("nav.timeline") }}
            </button>
            <button
              :class="{ 'is-active': galleryMode === 'folders' }"
              @click="galleryMode = 'folders'"
            >
              {{ t("nav.folders") }}
            </button>
          </div>
          <div v-if="galleryMode === 'timeline'" class="segmented">
            <button
              :class="{ 'is-active': groupMode === 'day' }"
              @click="groupMode = 'day'"
            >
              {{ t("gallery.byDay") }}
            </button>
            <button
              :class="{ 'is-active': groupMode === 'month' }"
              @click="groupMode = 'month'"
            >
              {{ t("gallery.byMonth") }}
            </button>
          </div>
        </div>

        <div v-if="galleryMode === 'timeline'" class="flex flex-wrap items-center gap-2">
          <label
            v-if="auth.state.user?.is_admin"
            class="inline-flex items-center gap-2 rounded-full border border-black/[0.07] bg-white px-3 py-2 text-[10px] font-semibold text-black/48"
          >
            <Users :size="13" />
            <select v-model="memberFilter" class="bg-transparent pr-1 outline-none">
              <option value="all">{{ t("gallery.allMembers") }}</option>
              <option v-for="member in members" :key="member.id" :value="member.id">
                {{ member.display_name }}
              </option>
            </select>
          </label>
          <div class="segmented">
            <button
              v-for="option in filterOptions"
              :key="option.value"
              :class="{ 'is-active': storageFilter === option.value }"
              class="!inline-flex !items-center !gap-1.5"
              @click="storageFilter = option.value"
            >
              <component :is="option.icon" :size="13" />
              {{ option.label }}
            </button>
          </div>
          <span class="rounded-full bg-black/[0.035] px-3 py-2 text-[10px] font-semibold text-black/38">
            {{ formatNumber(total) }} {{ t("common.items") }}
          </span>
        </div>
        <span
          v-else
          class="flex flex-wrap items-center gap-2"
        >
          <label
            v-if="auth.state.user?.is_admin"
            class="inline-flex items-center gap-2 rounded-full border border-black/[0.07] bg-white px-3 py-2 text-[10px] font-semibold text-black/48"
          >
            <Users :size="13" />
            <select v-model="memberFilter" class="bg-transparent pr-1 outline-none">
              <option value="all">{{ t("gallery.allMembers") }}</option>
              <option v-for="member in members" :key="member.id" :value="member.id">
                {{ member.display_name }}
              </option>
            </select>
          </label>
          <span class="rounded-full bg-black/[0.035] px-3 py-2 text-[10px] font-semibold text-black/38">
            {{ t("gallery.folderCount", { count: formatNumber(folders.length) }) }}
          </span>
        </span>
      </div>

      <div
        v-if="selectionMode"
        class="flex items-center gap-2 rounded-2xl bg-moss-50 px-3.5 py-2.5 text-[11px] leading-relaxed text-moss-700"
      >
        <CheckSquare :size="14" class="shrink-0" />
        {{ t("gallery.dragHint") }}
      </div>
    </section>

    <p v-if="error" class="mt-5 rounded-2xl bg-red-50 px-4 py-3 text-xs text-red-600">
      {{ error }}
    </p>

    <div
      v-if="galleryMode === 'timeline'"
      ref="pageRoot"
      class="relative mt-7"
      :class="{ 'select-none': selectionMode }"
      @pointerdown="startMarquee"
    >
      <div
        v-if="marquee.active"
        class="pointer-events-none absolute z-20 rounded-lg border border-moss-500 bg-moss-500/10"
        :style="{
          left: `${marquee.left}px`,
          top: `${marquee.top}px`,
          width: `${marquee.width}px`,
          height: `${marquee.height}px`,
        }"
      />

      <div v-if="loading && !items.length" class="space-y-8">
        <div v-for="section in 2" :key="section">
          <div class="mb-4 h-5 w-44 animate-pulse rounded-full bg-black/[0.055]" />
          <div class="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-5">
            <div
              v-for="card in 10"
              :key="card"
              class="aspect-[4/3] animate-pulse rounded-[20px] bg-black/[0.055]"
              :class="{ 'sm:col-span-2': card === 3 }"
            />
          </div>
        </div>
      </div>

      <div v-else-if="groups.length" class="space-y-10">
        <section v-for="group in groups" :key="group.key">
          <div class="mb-4 flex flex-wrap items-end justify-between gap-3 border-b border-black/[0.06] pb-3">
            <div class="flex items-end gap-3">
              <h2 class="text-xl font-bold tracking-[-0.03em] sm:text-2xl">
                {{ group.label }}
              </h2>
              <span class="mb-0.5 text-[11px] text-black/35">
                {{ formatNumber(group.items.length) }} {{ t("common.items") }} · {{ formatBytes(group.bytes) }}
              </span>
            </div>
            <button
              class="inline-flex items-center gap-1.5 rounded-full border border-black/[0.07] bg-white px-3 py-1.5 text-[10px] font-semibold text-black/48 transition hover:border-moss-400 hover:text-moss-700"
              :disabled="groupSelecting === group.key"
              @click="toggleWholeGroup(group)"
            >
              <LoaderCircle
                v-if="groupSelecting === group.key"
                :size="12"
                class="animate-spin"
              />
              <Check v-else :size="12" />
              {{
                group.items.every((item) => selectedMap.has(item.id))
                  ? t("gallery.cancelGroup")
                  : groupMode === "month"
                    ? t("gallery.selectMonth")
                    : t("gallery.selectDay")
              }}
            </button>
          </div>
          <div class="masonry">
            <MediaCard
              v-for="media in group.items"
              :key="media.id"
              :media="media"
              :selection-mode="selectionMode"
              :selected="selectedMap.has(media.id)"
              @toggle="toggleMedia"
              @open="preview = $event"
            />
          </div>
        </section>

        <div v-if="currentPage < totalPages" class="flex justify-center pt-1">
          <button
            class="soft-button min-w-40"
            :disabled="loadingMore"
            @click="loadPage(false)"
          >
            <LoaderCircle v-if="loadingMore" :size="15" class="animate-spin" />
            <CalendarDays v-else :size="15" />
            {{ loadingMore ? t("gallery.loadingMore") : t("gallery.loadMore") }}
          </button>
        </div>
      </div>

      <div v-else class="panel flex flex-col items-center justify-center px-6 py-20 text-center">
        <div class="grid h-14 w-14 place-items-center rounded-2xl bg-black/[0.04] text-black/26">
          <ImageIcon :size="24" />
        </div>
        <p class="mt-5 text-sm font-semibold">{{ t("gallery.noMedia") }}</p>
        <p class="mt-1 text-xs text-black/36">{{ t("gallery.noMediaHint") }}</p>
      </div>
    </div>

    <section v-else class="mt-7">
      <div v-if="foldersError" class="mb-4 rounded-2xl bg-red-50 px-4 py-3 text-xs text-red-600">
        {{ foldersError }}
      </div>

      <template v-if="selectedFolder">
        <div class="flex flex-wrap items-end justify-between gap-3 border-b border-black/[0.06] pb-4">
          <div class="flex items-center gap-3">
            <button
              class="grid h-10 w-10 place-items-center rounded-full bg-white text-black/50 shadow-sm transition hover:text-ink"
              :aria-label="t('gallery.backToFolders')"
              @click="selectedFolder = ''"
            >
              <ArrowLeft :size="17" />
            </button>
            <div>
              <p class="text-[10px] font-bold uppercase tracking-[0.15em] text-moss-600">
                {{ t("gallery.folderLabel") }}
              </p>
              <h2 class="mt-1 text-2xl font-bold tracking-[-0.03em]">
                {{ selectedFolder }}
              </h2>
              <p class="mt-1 text-[10px] text-black/36">
                {{ selectedFolderSummary?.display_name }} · @{{ selectedFolderSummary?.username }}
              </p>
            </div>
          </div>
          <button
            v-if="selectedFolderSummary?.mac_local_count"
            class="soft-button"
            @click="migrateCurrentFolder"
          >
            <MoveRight :size="15" />
            {{ t("gallery.migrateFolder") }}
          </button>
        </div>

        <div v-if="folderDetailLoading" class="mt-5 grid grid-cols-2 gap-3 sm:grid-cols-4 lg:grid-cols-6">
          <div
            v-for="index in 12"
            :key="index"
            class="aspect-square animate-pulse rounded-2xl bg-black/[0.055]"
          />
        </div>
        <div v-else-if="folderItems.length" class="masonry mt-5">
          <MediaCard
            v-for="media in folderItems"
            :key="media.id"
            :media="media"
            :selection-mode="false"
            :selected="false"
            @open="preview = $event"
          />
        </div>
        <div v-else class="panel mt-5 py-16 text-center text-sm text-black/38">
          {{ t("gallery.folderEmpty") }}
        </div>
      </template>

      <template v-else>
        <div v-if="foldersLoading" class="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-4">
          <div
            v-for="index in 8"
            :key="index"
            class="aspect-[4/3] animate-pulse rounded-[22px] bg-black/[0.055]"
          />
        </div>
        <div v-else-if="folders.length" class="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-4">
          <article
            v-for="folder in folders"
            :key="`${folder.user_id}:${folder.folder_name}`"
            class="group overflow-hidden rounded-[24px] border border-black/[0.06] bg-white shadow-sm transition hover:-translate-y-0.5 hover:shadow-soft"
          >
            <button
              class="relative block aspect-[4/3] w-full overflow-hidden bg-[#e2e4de]"
              @click="openFolder(folder)"
            >
              <img
                :src="assetUrl(folder.cover_thumb_url)"
                :alt="folder.folder_name"
                loading="lazy"
                class="h-full w-full object-cover transition duration-500 group-hover:scale-[1.025]"
              />
              <span class="absolute left-2.5 top-2.5 inline-flex items-center gap-1 rounded-full bg-black/58 px-2 py-1 text-[9px] font-semibold text-white backdrop-blur">
                <FolderOpen :size="11" />
                {{ folder.media_count }} {{ t("common.items") }}
              </span>
              <span class="absolute right-2.5 top-2.5 rounded-full bg-white/90 px-2 py-1 text-[9px] font-semibold text-ink backdrop-blur">
                {{
                  folder.storage_location === "mac_local"
                    ? t("viewer.localComputer")
                    : folder.storage_location === "external_disk"
                      ? t("viewer.mobileDisk")
                      : t("gallery.mixed")
                }}
              </span>
            </button>
            <div class="p-3.5">
              <button class="block w-full text-left" @click="openFolder(folder)">
                <p class="truncate font-mono text-[12px] font-bold">
                  {{ folder.folder_name }}
                </p>
                <p class="mt-1 truncate text-[10px] font-semibold text-moss-700">
                  {{ folder.display_name }} · @{{ folder.username }}
                </p>
                <p class="mt-1 text-[10px] text-black/36">
                  {{ formatBytes(folder.total_size) }}
                  · {{ folder.mac_local_count }} {{ t("viewer.localComputer") }} /
                  {{ folder.external_disk_count }} {{ t("viewer.mobileDisk") }}
                </p>
              </button>
              <button
                class="mt-3 inline-flex items-center gap-1.5 text-[10px] font-semibold text-moss-700 disabled:opacity-35"
                :disabled="folder.mac_local_count === 0"
                @click="openFolderMigration(folder)"
              >
                <MoveRight :size="12" />
                {{ t("gallery.migrateWholeFolder") }}
              </button>
            </div>
          </article>
        </div>
        <div v-else class="panel flex flex-col items-center justify-center px-6 py-20 text-center">
          <Folder :size="28" class="text-black/22" />
          <p class="mt-4 text-sm font-semibold">{{ t("gallery.noFolders") }}</p>
          <p class="mt-1 text-xs text-black/36">{{ t("gallery.noFoldersHint") }}</p>
        </div>
      </template>
    </section>

    <Transition name="page">
      <div
        v-if="galleryMode === 'timeline' && (selectionMode || selectedMap.size)"
        class="fixed bottom-4 left-1/2 z-50 w-[min(760px,calc(100vw-1.5rem))] -translate-x-1/2 rounded-[24px] border border-white/10 bg-ink/95 p-3 text-white shadow-float backdrop-blur-xl lg:left-[calc(50%+124px)]"
      >
        <div class="flex flex-wrap items-center gap-3">
          <div class="flex min-w-0 flex-1 items-center gap-3 px-1">
            <span class="grid h-10 w-10 shrink-0 place-items-center rounded-2xl bg-white/10 text-sm font-bold">
              {{ selectedMap.size }}
            </span>
            <div class="min-w-0">
              <p class="truncate text-sm font-semibold">{{ t("gallery.selected", { count: selectedMap.size }) }}</p>
              <p class="mt-0.5 text-[10px] text-white/38">
                {{ selectedMacItems.length }} {{ t("common.items") }} · {{ formatBytes(selectedBytes) }}
              </p>
            </div>
          </div>
          <button
            class="rounded-full p-2.5 text-white/45 transition hover:bg-white/10 hover:text-white"
            :aria-label="t('common.clear')"
            @click="clearSelection"
          >
            <X :size="17" />
          </button>
          <button
            class="inline-flex items-center gap-2 rounded-full bg-[#cfe6d4] px-4 py-2.5 text-xs font-bold text-[#1d3929] transition hover:bg-white disabled:cursor-not-allowed disabled:opacity-40"
            :disabled="!selectedMacItems.length"
            @click="openMigration"
          >
            <MoveRight :size="15" />
            {{ t("gallery.migrateToDisk") }}
          </button>
        </div>
      </div>
    </Transition>

    <MediaPreview :media="preview" @close="preview = null" />
    <MigrationModal
      :open="migrationOpen"
      :items="migrationItems"
      :disks="store.state.disks"
      :folder-name="migrationFolder"
      :user-id="migrationUserId"
      @close="
        migrationOpen = false;
        migrationFolder = null;
        migrationFolderUserId = null;
        folderMigrationItems = [];
      "
      @finished="onMigrationFinished"
    />
    <DiskRegisterModal
      :open="registerOpen"
      @close="registerOpen = false"
      @registered="onDiskRegistered"
    />
  </div>
</template>
