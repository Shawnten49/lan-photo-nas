<script setup lang="ts">
import { Check, HardDrive, Laptop, Play, WifiOff } from "lucide-vue-next";
import { computed, ref } from "vue";
import { assetUrl } from "../api/client";
import type { MediaItem } from "../api/types";
import { formatDuration } from "../utils/format";

const props = defineProps<{
  media: MediaItem;
  selectionMode: boolean;
  selected: boolean;
}>();

const emit = defineEmits<{
  toggle: [media: MediaItem];
  open: [media: MediaItem];
}>();

const imageFailed = ref(false);
const aspectRatio = computed(() => {
  if (!props.media.width || !props.media.height) return "4 / 3";
  return `${props.media.width} / ${props.media.height}`;
});

function activate(): void {
  if (props.selectionMode) emit("toggle", props.media);
  else emit("open", props.media);
}
</script>

<template>
  <button
    type="button"
    class="group relative block w-full overflow-hidden rounded-[20px] bg-[#e3e5df] text-left shadow-sm outline-none ring-offset-2 transition duration-200 hover:-translate-y-0.5 hover:shadow-soft focus-visible:ring-2 focus-visible:ring-moss-500"
    :class="{ 'ring-[3px] ring-moss-500': selected }"
    :data-media-card="media.id"
    :data-media-id="media.id"
    @click="activate"
  >
    <div
      class="relative overflow-hidden bg-[#dfe3dc]"
      :style="{ aspectRatio }"
    >
      <img
        v-if="!imageFailed"
        :src="assetUrl(media.thumb_url)"
        :alt="media.file_name"
        loading="lazy"
        decoding="async"
        class="h-full w-full object-cover transition duration-500 group-hover:scale-[1.025]"
        :class="{ 'grayscale opacity-55': !media.is_online }"
        @error="imageFailed = true"
      />
      <div
        v-else
        class="grid h-full w-full place-items-center bg-gradient-to-br from-[#d9ded7] to-[#ebece6] text-black/22"
      >
        <span class="text-[11px] font-semibold">{{ $t("media.previewUnavailable") }}</span>
      </div>

      <div class="absolute inset-x-0 top-0 flex items-start justify-between gap-2 p-2.5">
        <span
          v-if="selectionMode"
          class="grid h-7 w-7 place-items-center rounded-full border-2 shadow-sm backdrop-blur"
          :class="
            selected
              ? 'border-moss-500 bg-moss-500 text-white'
              : 'border-white/85 bg-black/20 text-transparent'
          "
        >
          <Check :size="14" :stroke-width="3" />
        </span>
        <span
          class="ml-auto inline-flex max-w-[74%] items-center gap-1.5 rounded-full border border-white/20 bg-ink/65 px-2.5 py-1 text-[9px] font-semibold text-white backdrop-blur-md sm:text-[10px]"
          :class="{ '!bg-black/45 !text-white/55': !media.is_online }"
        >
          <Laptop v-if="media.storage_type === 'mac_local'" :size="11" />
          <HardDrive v-else :size="11" />
          <span class="truncate">
            {{ media.storage_type === "mac_local" ? $t("viewer.localComputer") : media.disk_name ?? $t("common.storage") }}
          </span>
          <WifiOff v-if="!media.is_online" :size="10" />
        </span>
      </div>

      <div
        v-if="media.media_type === 'video'"
        class="absolute inset-0 grid place-items-center"
      >
        <span class="grid h-10 w-10 place-items-center rounded-full bg-black/30 text-white backdrop-blur-sm">
          <Play :size="17" fill="currentColor" class="ml-0.5" />
        </span>
      </div>

      <span
        v-if="media.media_type === 'video' && media.duration"
        class="absolute bottom-2 right-2 rounded-full bg-black/55 px-2 py-1 text-[9px] font-semibold text-white backdrop-blur"
      >
        {{ formatDuration(media.duration) }}
      </span>

      <div
        v-if="!media.is_available"
        class="absolute inset-x-2 bottom-2 rounded-xl bg-black/55 px-2.5 py-1.5 text-[10px] font-medium text-white backdrop-blur"
      >
        {{ media.is_online ? $t("media.originalUnavailable") : $t("media.diskDisconnectedThumb") }}
      </div>
    </div>
  </button>
</template>

