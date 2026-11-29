<script setup lang="ts">
import type { Component } from "vue";

defineProps<{
  label: string;
  value: string;
  detail: string;
  icon: Component;
  tone: "ink" | "moss" | "sand";
}>();
</script>

<template>
  <article
    class="panel relative min-h-[174px] overflow-hidden p-5 sm:p-6"
    :class="{
      '!bg-ink !text-white': tone === 'ink',
      '!bg-[#dceadf]': tone === 'moss',
      '!bg-[#ece8dc]': tone === 'sand',
    }"
  >
    <div
      class="absolute -right-7 -top-7 h-28 w-28 rounded-full border-[22px]"
      :class="tone === 'ink' ? 'border-white/[0.045]' : 'border-black/[0.035]'"
    />
    <div
      class="grid h-10 w-10 place-items-center rounded-2xl"
      :class="
        tone === 'ink'
          ? 'bg-white/10 text-white'
          : 'bg-white/65 text-ink'
      "
    >
      <component :is="icon" :size="19" />
    </div>
    <p class="mt-6 text-[11px] font-semibold uppercase tracking-[0.12em] opacity-45">
      {{ label }}
    </p>
    <p class="mt-1 text-[clamp(1.45rem,2.8vw,2rem)] font-bold tracking-[-0.04em]">
      {{ value }}
    </p>
    <p class="mt-2 text-xs opacity-52">{{ detail }}</p>
  </article>
</template>

