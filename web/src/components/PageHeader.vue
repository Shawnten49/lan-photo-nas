<script setup lang="ts">
defineProps<{
  eyebrow?: string;
  title: string;
  description?: string;
}>();
</script>

<template>
  <header class="flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
    <div>
      <p
        v-if="eyebrow"
        class="mb-2 text-[10px] font-bold uppercase tracking-[0.2em] text-moss-600"
      >
        {{ eyebrow }}
      </p>
      <h1 class="text-[clamp(2rem,4vw,3.35rem)] font-bold leading-[0.98] tracking-[-0.045em]">
        {{ title }}
      </h1>
      <p v-if="description" class="mt-3 max-w-2xl text-sm leading-relaxed text-black/48">
        {{ description }}
      </p>
    </div>
    <div class="flex shrink-0 items-center gap-2">
      <slot />
    </div>
  </header>
</template>

