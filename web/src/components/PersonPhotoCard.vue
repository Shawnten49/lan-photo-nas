<script setup lang="ts">
import { Check, Play } from "lucide-vue-next";
import { computed, ref } from "vue";
import { assetUrl } from "../api/client";
import type { PersonMediaItem } from "../api/types";
import { formatDuration } from "../utils/format";

const props = defineProps<{
  media: PersonMediaItem;
  selectionMode: boolean;
  selected: boolean;
}>();

const emit = defineEmits<{
  select: [media: PersonMediaItem];
  open: [media: PersonMediaItem];
}>();

const imageFailed = ref(false);
const aspectRatio = computed(() => {
  if (!props.media.width || !props.media.height) return "4 / 3";
  return `${props.media.width} / ${props.media.height}`;
});

function activate(): void {
  if (props.selectionMode) emit("select", props.media);
  else emit("open", props.media);
}
</script>

<template>
  <button
    type="button"
    class="group relative block w-full overflow-hidden rounded-[18px] bg-[#e1e4de] text-left shadow-sm outline-none ring-offset-2 transition duration-200 hover:-translate-y-0.5 hover:shadow-soft focus-visible:ring-2 focus-visible:ring-moss-500"
    :class="{ 'ring-[3px] ring-moss-500': selected }"
    @click="activate"
  >
    <div class="relative overflow-hidden" :style="{ aspectRatio }">
      <img
        v-if="!imageFailed"
        :src="assetUrl(media.thumb_url)"
        :alt="media.file_name"
        loading="lazy"
        decoding="async"
        class="h-full w-full object-cover transition duration-500 group-hover:scale-[1.025]"
        @error="imageFailed = true"
      />
      <div
        v-else
        class="grid h-full w-full place-items-center bg-gradient-to-br from-[#d9ded7] to-[#ebece6] text-[10px] font-semibold text-black/25"
      >
        {{ $t("media.previewUnavailable") }}
      </div>

      <span
        v-if="selectionMode"
        class="absolute left-2.5 top-2.5 grid h-7 w-7 place-items-center rounded-full border-2 shadow-sm"
        :class="
          selected
            ? 'border-moss-500 bg-moss-500 text-white'
            : 'border-white/90 bg-black/20 text-transparent'
        "
      >
        <Check :size="14" :stroke-width="3" />
      </span>
      <span
        v-if="media.media_type === 'video'"
        class="absolute inset-0 grid place-items-center"
      >
        <span class="grid h-9 w-9 place-items-center rounded-full bg-black/32 text-white backdrop-blur-sm">
          <Play :size="15" fill="currentColor" class="ml-0.5" />
        </span>
      </span>
      <span
        v-if="media.media_type === 'video' && media.duration"
        class="absolute bottom-2 right-2 rounded-full bg-black/58 px-2 py-1 text-[9px] font-semibold text-white backdrop-blur"
      >
        {{ formatDuration(media.duration) }}
      </span>
    </div>
  </button>
</template>
