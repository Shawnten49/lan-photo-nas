<script setup lang="ts">
import {
  ArrowRight,
  HardDrive,
  Image as ImageIcon,
  Images,
  Laptop,
  RefreshCw,
} from "lucide-vue-next";
import { computed, onMounted, ref } from "vue";
import { RouterLink } from "vue-router";
import { useI18n } from "vue-i18n";
import { getApiErrorMessage } from "../api/client";
import { getTimeline } from "../api/media";
import type { MediaItem } from "../api/types";
import DiskRegisterModal from "../components/DiskRegisterModal.vue";
import DiskStatusBar from "../components/DiskStatusBar.vue";
import MediaCard from "../components/MediaCard.vue";
import MediaPreview from "../components/MediaPreview.vue";
import PageHeader from "../components/PageHeader.vue";
import StatCard from "../components/StatCard.vue";
import { useNasStore } from "../stores/nas";
import { formatBytes, formatNumber } from "../utils/format";
import { currentIntlLocale } from "../i18n";

const store = useNasStore();
const { t } = useI18n();
const recent = ref<MediaItem[]>([]);
const recentLoading = ref(false);
const recentError = ref("");
const registerOpen = ref(false);
const preview = ref<MediaItem | null>(null);

const totalDetail = computed(() =>
  t("dashboard.totalDetail", {
    photos: formatNumber(store.state.stats.total_images),
    videos: formatNumber(store.state.stats.total_videos),
  }),
);
const today = computed(() =>
  new Intl.DateTimeFormat(currentIntlLocale(), {
    month: "long",
    day: "numeric",
    weekday: "long",
  }).format(new Date()),
);

async function loadRecent(): Promise<void> {
  recentLoading.value = true;
  recentError.value = "";
  try {
    const page = await getTimeline({ page: 1, page_size: 10 });
    recent.value = page.items;
  } catch (error) {
    recentError.value = getApiErrorMessage(error);
  } finally {
    recentLoading.value = false;
  }
}

async function refreshAll(): Promise<void> {
  await Promise.all([store.loadDashboard(), loadRecent()]);
}

async function onDiskRegistered(): Promise<void> {
  await store.loadDashboard();
}

onMounted(refreshAll);
</script>

<template>
  <div class="mx-auto max-w-[1540px] px-4 pb-16 pt-7 sm:px-7 sm:pt-9 lg:px-10 lg:pt-12">
    <PageHeader
      :eyebrow="t('dashboard.eyebrow')"
      :title="t('dashboard.title')"
      :description="t('dashboard.description', { date: today })"
    >
      <button class="soft-button" :disabled="store.state.statsLoading" @click="refreshAll">
        <RefreshCw :size="15" :class="{ 'animate-spin': store.state.statsLoading }" />
        {{ t("dashboard.refresh") }}
      </button>
    </PageHeader>

    <p v-if="store.state.statsError" class="mt-5 rounded-2xl bg-red-50 px-4 py-3 text-xs text-red-600">
      {{ store.state.statsError }}
    </p>

    <section class="mt-8 grid gap-3 sm:grid-cols-3">
      <StatCard
        :label="t('dashboard.totalMedia')"
        :value="formatNumber(store.state.stats.total_items)"
        :detail="totalDetail"
        :icon="Images"
        tone="ink"
      />
      <StatCard
        :label="t('dashboard.localUsage')"
        :value="formatBytes(store.state.stats.mac_local_bytes)"
        :detail="t('dashboard.localFiles', { count: formatNumber(store.state.stats.mac_local_count) })"
        :icon="Laptop"
        tone="sand"
      />
      <StatCard
        :label="t('dashboard.coldArchive')"
        :value="formatBytes(store.state.stats.external_disk_bytes)"
        :detail="t('dashboard.archivedFiles', { count: formatNumber(store.state.stats.external_disk_count) })"
        :icon="HardDrive"
        tone="moss"
      />
    </section>

    <section class="mt-4 grid gap-4 xl:grid-cols-[minmax(0,1fr)_300px]">
      <DiskStatusBar
        :disks="store.state.disks"
        :loading="store.state.disksLoading"
        @refresh="store.loadDisks"
        @scan="registerOpen = true"
      />

      <aside class="panel relative overflow-hidden bg-[#17201c] p-6 text-white">
        <div class="absolute -right-14 -top-14 h-44 w-44 rounded-full border-[32px] border-white/[0.035]" />
        <p class="text-[10px] font-bold uppercase tracking-[0.18em] text-white/34">
          Storage flow
        </p>
        <h2 class="mt-5 text-2xl font-bold leading-tight tracking-[-0.035em]">
          {{ t("dashboard.flowTitle") }}
        </h2>
        <p class="mt-3 text-xs leading-relaxed text-white/38">
          {{ t("dashboard.flowBody") }}
        </p>
        <RouterLink
          to="/gallery"
          class="mt-7 inline-flex items-center gap-2 rounded-full bg-[#cfe6d4] px-4 py-2.5 text-xs font-bold text-[#203a2c] transition hover:bg-white"
        >
          {{ t("dashboard.openTimeline") }}
          <ArrowRight :size="14" />
        </RouterLink>
      </aside>
    </section>

    <section class="mt-10">
      <div class="flex items-end justify-between gap-4">
        <div>
          <p class="text-[10px] font-bold uppercase tracking-[0.17em] text-moss-600">{{ t("dashboard.recentEyebrow") }}</p>
          <h2 class="mt-2 text-2xl font-bold tracking-[-0.035em] sm:text-3xl">{{ t("dashboard.recent") }}</h2>
        </div>
        <RouterLink
          to="/gallery"
          class="inline-flex items-center gap-1.5 text-xs font-semibold text-black/45 transition hover:text-ink"
        >
          {{ t("common.viewAll") }}
          <ArrowRight :size="13" />
        </RouterLink>
      </div>

      <div
        v-if="recentLoading && !recent.length"
        class="mt-5 grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-5"
      >
        <div
          v-for="index in 5"
          :key="index"
          class="aspect-[4/3] animate-pulse rounded-[20px] bg-black/[0.055]"
        />
      </div>
      <div v-else-if="recent.length" class="masonry mt-5">
        <MediaCard
          v-for="item in recent"
          :key="item.id"
          :media="item"
          :selection-mode="false"
          :selected="false"
          @open="preview = $event"
        />
      </div>
      <div v-else class="panel mt-5 flex flex-col items-center justify-center px-6 py-14 text-center">
        <div class="grid h-12 w-12 place-items-center rounded-2xl bg-black/[0.04] text-black/28">
          <ImageIcon :size="22" />
        </div>
        <p class="mt-4 text-sm font-semibold">
          {{ recentError || t("dashboard.empty") }}
        </p>
        <p class="mt-1 text-xs text-black/35">
          {{ recentError ? t("dashboard.checkBackend") : t("dashboard.startHint") }}
        </p>
        <RouterLink
          v-if="!recentError"
          to="/legacy"
          class="mt-5 inline-flex items-center gap-2 text-xs font-bold text-moss-700"
        >
          {{ t("dashboard.linkLegacy") }}
          <ArrowRight :size="13" />
        </RouterLink>
      </div>
    </section>

    <DiskRegisterModal
      :open="registerOpen"
      @close="registerOpen = false"
      @registered="onDiskRegistered"
    />
    <MediaPreview :media="preview" @close="preview = null" />
  </div>
</template>

