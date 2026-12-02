<script setup lang="ts">
import {
  CalendarDays,
  HardDrive,
  Image as ImageIcon,
  LoaderCircle,
  MapPin,
  WifiOff,
  X,
} from "lucide-vue-next";
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { assetUrl } from "../api/client";
import type { MediaItem } from "../api/types";
import { formatBytes, formatDuration, formatMediaDate } from "../utils/format";

const props = defineProps<{
  media: MediaItem | null;
}>();

const emit = defineEmits<{
  close: [];
}>();

const failed = ref(false);
const loaded = ref(false);
const rawUrl = computed(() =>
  props.media ? assetUrl(props.media.raw_url) : "",
);

function close(): void {
  emit("close");
}

function onKeydown(event: KeyboardEvent): void {
  if (event.key === "Escape") close();
}

watch(
  () => props.media,
  () => {
    failed.value = false;
    loaded.value = false;
    window.removeEventListener("keydown", onKeydown);
    if (props.media) window.addEventListener("keydown", onKeydown);
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  window.removeEventListener("keydown", onKeydown);
});
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div
        v-if="media"
        class="fixed inset-0 z-[75] flex items-center justify-center bg-black/78 p-3 backdrop-blur-md sm:p-8"
        @click.self="close"
      >
        <button
          class="absolute right-4 top-4 z-10 grid h-10 w-10 place-items-center rounded-full bg-white/10 text-white backdrop-blur hover:bg-white/20"
          :aria-label="$t('media.closePreview')"
          @click="close"
        >
          <X :size="20" />
        </button>

        <div class="grid max-h-full w-full max-w-6xl gap-3 lg:grid-cols-[minmax(0,1fr)_270px]">
          <div class="relative flex min-h-[240px] items-center justify-center overflow-hidden rounded-[22px] bg-black">
            <div v-if="media.is_available">
              <div v-if="!loaded && !failed" class="absolute inset-0 grid place-items-center">
                <LoaderCircle :size="26" class="animate-spin text-white/55" />
              </div>
              <video
                v-if="media.media_type === 'video'"
                :src="rawUrl"
                controls
                autoplay
                playsinline
                class="max-h-[calc(100vh-4rem)] min-h-[240px] w-full bg-black object-contain"
                @loadeddata="loaded = true"
                @error="failed = true"
              />
              <img
                v-else
                :src="rawUrl"
                :alt="media.file_name"
                class="max-h-[calc(100vh-4rem)] w-full object-contain"
                @load="loaded = true"
                @error="failed = true"
              />
              <div
                v-if="failed"
                class="absolute inset-0 grid place-items-center bg-black/85 p-6 text-center text-sm text-white/65"
              >
                {{ $t("media.originalUnavailable") }}
              </div>
            </div>
            <div v-else class="px-8 py-16 text-center text-white">
              <WifiOff :size="32" class="mx-auto text-white/42" />
              <p class="mt-4 font-semibold">
                {{ media.is_online ? $t("media.originalUnavailable") : `${media.disk_name ?? $t("viewer.mobileDisk")} · ${$t("common.notConnected")}` }}
              </p>
              <p class="mt-2 text-xs leading-relaxed text-white/42">
                {{ $t("media.thumbnailNotice") }}
              </p>
            </div>
          </div>

          <aside class="rounded-[22px] bg-white/95 p-5">
            <p class="break-all text-sm font-bold leading-snug">{{ media.file_name }}</p>
            <div class="mt-5 space-y-3.5 text-xs">
              <p class="flex items-center gap-2.5 text-black/48">
                <CalendarDays :size="15" class="text-black/30" />
                {{ formatMediaDate(media.taken_at, true) }}
              </p>
              <p class="flex items-center gap-2.5 text-black/48">
                <ImageIcon :size="15" class="text-black/30" />
                {{ media.width }} × {{ media.height }}
                <span v-if="media.duration">· {{ formatDuration(media.duration) }}</span>
              </p>
              <p class="flex items-center gap-2.5 text-black/48">
                <HardDrive :size="15" class="text-black/30" />
                {{ media.storage_type === "mac_local" ? $t("viewer.localComputer") : media.disk_name ?? $t("viewer.mobileDisk") }}
              </p>
              <p class="flex items-center gap-2.5 text-black/48">
                <MapPin :size="15" class="text-black/30" />
                <span class="break-all">{{ media.relative_path }}</span>
              </p>
            </div>
            <div class="mt-5 border-t border-black/[0.06] pt-4">
              <p class="text-[10px] font-bold uppercase tracking-[0.12em] text-black/30">
                {{ $t("media.fileSize") }}
              </p>
              <p class="mt-1 text-base font-bold">{{ formatBytes(media.file_size) }}</p>
              <p class="mt-3 break-all font-mono text-[9px] leading-relaxed text-black/24">
                {{ media.file_hash }}
              </p>
            </div>
          </aside>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

