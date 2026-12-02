<script setup lang="ts">
import { Languages } from "lucide-vue-next";
import { useI18n } from "vue-i18n";
import {
  setLocale,
  type AppLocale,
} from "../i18n";

withDefaults(
  defineProps<{
    compact?: boolean;
  }>(),
  { compact: false },
);

const { t, locale } = useI18n();

function choose(locale: AppLocale): void {
  setLocale(locale);
}
</script>

<template>
  <div
    class="inline-flex items-center rounded-full border border-black/[0.07] bg-white/90 p-1 shadow-sm"
    :title="t('language.label')"
  >
    <Languages :size="13" class="mx-1.5 shrink-0 text-black/35" />
    <button
      v-for="option in (['zh', 'en'] as AppLocale[])"
      :key="option"
      class="rounded-full px-2.5 py-1 text-[10px] font-bold transition"
      :class="
        locale === option
          ? 'bg-ink text-white'
          : 'text-black/40 hover:text-ink'
      "
      @click="choose(option)"
    >
      {{ option === "zh" ? (compact ? t("language.shortZh") : t("language.zh")) : (compact ? t("language.shortEn") : t("language.en")) }}
    </button>
  </div>
</template>
