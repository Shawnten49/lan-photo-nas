<script setup lang="ts">
defineProps<{
  compact?: boolean;
}>();
</script>

<template>
  <span class="inline-flex items-center gap-2.5" aria-label="LanPhotoNAS">
    <span
      class="relative grid size-9 shrink-0 place-items-center overflow-hidden rounded-xl bg-brand-600 shadow-blue"
    >
      <svg viewBox="0 0 36 36" class="size-6" aria-hidden="true">
        <path d="M9.5 12.2 18 7.5l8.5 4.7L18 17 9.5 12.2Z" fill="white" />
        <path d="m9.5 17 8.5 4.7 8.5-4.7v3.7L18 25.4 9.5 20.7V17Z" fill="#c7d2fe" />
        <path d="m9.5 23.2 8.5 4.7 8.5-4.7V26L18 30.5 9.5 26v-2.8Z" fill="#a5b4fc" />
      </svg>
    </span>
    <span v-if="!compact" class="text-[17px] font-extrabold tracking-[-0.035em] text-ink">
      LanPhoto<span class="text-brand-600">NAS</span>
    </span>
  </span>
</template>
