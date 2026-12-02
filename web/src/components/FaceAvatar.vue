<script setup lang="ts">
import { UserRound } from "lucide-vue-next";
import { computed, ref, watch } from "vue";
import { assetUrl } from "../api/client";
import type { PersonFaceBox } from "../api/types";

const props = withDefaults(
  defineProps<{
    src: string | null;
    avatarSrc?: string | null;
    imageWidth?: number | null;
    imageHeight?: number | null;
    bbox?: PersonFaceBox | {
      bbox_x1: number | null;
      bbox_y1: number | null;
      bbox_x2: number | null;
      bbox_y2: number | null;
    } | null;
    size?: number;
    alt?: string;
  }>(),
  {
    avatarSrc: null,
    imageWidth: null,
    imageHeight: null,
    bbox: null,
    size: 112,
    alt: "",
  },
);

const avatarFailed = ref(false);
const cropFailed = ref(false);
const directAvatar = computed(() =>
  Boolean(props.avatarSrc && !avatarFailed.value),
);
const visibleSource = computed(() => {
  if (directAvatar.value) return props.avatarSrc;
  return cropFailed.value ? null : props.src;
});
const imageStyle = computed(() => {
  if (directAvatar.value) {
    return {
      width: "100%",
      height: "100%",
      left: "0",
      top: "0",
      objectFit: "cover" as const,
    };
  }
  const bbox = props.bbox;
  const imageWidth = props.imageWidth ?? 0;
  const imageHeight = props.imageHeight ?? 0;
  if (
    !bbox ||
    !imageWidth ||
    !imageHeight ||
    bbox.bbox_x1 == null ||
    bbox.bbox_y1 == null ||
    bbox.bbox_x2 == null ||
    bbox.bbox_y2 == null
  ) {
    return {
      width: "100%",
      height: "100%",
      left: "0",
      top: "0",
      objectFit: "cover" as const,
    };
  }

  const x1 = Math.max(0, Math.min(1, bbox.bbox_x1));
  const y1 = Math.max(0, Math.min(1, bbox.bbox_y1));
  const x2 = Math.max(x1, Math.min(1, bbox.bbox_x2));
  const y2 = Math.max(y1, Math.min(1, bbox.bbox_y2));
  const faceWidth = Math.max(1, (x2 - x1) * imageWidth);
  const faceHeight = Math.max(1, (y2 - y1) * imageHeight);

  // Add 20% breathing room on every side, then crop a square around the face.
  let cropSide = Math.max(faceWidth, faceHeight) * 1.4;
  cropSide = Math.min(cropSide, Math.min(imageWidth, imageHeight));
  const centerX = ((x1 + x2) / 2) * imageWidth;
  const centerY = ((y1 + y2) / 2) * imageHeight;
  const cropLeft = Math.max(
    0,
    Math.min(imageWidth - cropSide, centerX - cropSide / 2),
  );
  const cropTop = Math.max(
    0,
    Math.min(imageHeight - cropSide, centerY - cropSide / 2),
  );
  const cropWidthRatio = cropSide / imageWidth;
  const cropHeightRatio = cropSide / imageHeight;

  return {
    width: `${100 / cropWidthRatio}%`,
    height: "auto",
    maxWidth: "none",
    left: `${-(cropLeft / cropSide) * 100}%`,
    top: `${-(cropTop / cropSide) * 100}%`,
  };
});

watch(
  [() => props.src, () => props.avatarSrc],
  () => {
    avatarFailed.value = false;
    cropFailed.value = false;
  },
);

function handleError(): void {
  if (directAvatar.value) avatarFailed.value = true;
  else cropFailed.value = true;
}
</script>

<template>
  <div
    class="relative shrink-0 overflow-hidden rounded-full bg-[#e4e7df]"
    :style="{ width: `${size}px`, height: `${size}px` }"
  >
    <img
      v-if="visibleSource"
      :src="assetUrl(visibleSource)"
      :alt="alt"
      draggable="false"
      class="absolute select-none"
      :style="imageStyle"
      @error="handleError"
    />
    <div
      v-else
      class="grid h-full w-full place-items-center bg-gradient-to-br from-[#e7e9e3] to-[#d8ddd5] text-black/22"
    >
      <UserRound :size="Math.max(20, size * 0.34)" />
    </div>
  </div>
</template>
