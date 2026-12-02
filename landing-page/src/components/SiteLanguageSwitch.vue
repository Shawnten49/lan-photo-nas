<script setup lang="ts">
import { Languages } from "lucide-vue-next";
import { useI18n } from "vue-i18n";
import {
  setSiteLocale,
  type SiteLocale,
} from "../i18n";

withDefaults(
  defineProps<{
    compact?: boolean;
  }>(),
  { compact: false },
);

const { t, locale } = useI18n();

function choose(next: SiteLocale): void {
  if (locale.value !== next) setSiteLocale(next);
}
</script>

<template>
  <div class="inline-flex shrink-0 items-center rounded-xl border border-slate-200 bg-white p-1">
    <Languages v-if="!compact" :size="13" class="mx-1.5 text-slate-400" />
    <button
      v-for="option in (['zh', 'en'] as SiteLocale[])"
      :key="option"
      type="button"
      class="rounded-lg py-1.5 text-[11px] font-extrabold transition"
      :class="[
        compact ? 'px-2' : 'px-2.5',
        locale === option ? 'bg-ink text-white' : 'text-slate-500 hover:text-ink',
      ]"
      @click="choose(option)"
    >
      {{ t(`language.${option}`) }}
    </button>
  </div>
</template>
