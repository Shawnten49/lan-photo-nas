<script setup lang="ts">
import { Crown, Sparkles } from "lucide-vue-next";
import { computed } from "vue";
import { useI18n } from "vue-i18n";
import { useLicenseStore } from "../stores/license";

const props = withDefaults(
  defineProps<{
    compact?: boolean;
  }>(),
  { compact: false },
);

const license = useLicenseStore();
const { t } = useI18n();
const status = computed(() => license.state.status);
const freeLabel = computed(() => {
  const current = status.value?.current_count ?? 0;
  const limit = status.value?.trial_limit ?? 100;
  return props.compact
    ? t("license.freeCompact", { current, limit })
    : t("license.freeLong", { current, limit });
});
</script>

<template>
  <button
    v-if="license.state.loading && !status"
    class="inline-flex items-center gap-1.5 rounded-full border border-black/[0.06] bg-white/70 px-3 py-1.5 text-[10px] font-semibold text-black/40"
    disabled
  >
    {{ t("license.loading") }}
  </button>
  <button
    v-else-if="status?.is_pro"
    class="inline-flex items-center gap-1.5 rounded-full border border-emerald-200/70 bg-emerald-50 px-3 py-1.5 text-[10px] font-bold text-emerald-800 transition hover:bg-emerald-100"
    :title="`${t('license.pro')}${status.license_id ? ` · ${status.license_id}` : ''}`"
    @click="license.openModal()"
  >
    <Sparkles :size="13" />
    <span>{{ compact ? "PRO" : t("license.pro") }}</span>
  </button>
  <button
    v-else
    class="inline-flex max-w-full items-center gap-1.5 rounded-full border border-amber-200 bg-amber-50 px-3 py-1.5 text-[10px] font-bold text-amber-800 transition hover:border-amber-300 hover:bg-amber-100"
    @click="license.openModal()"
  >
    <Crown :size="13" class="shrink-0" />
    <span class="truncate">{{ freeLabel }}</span>
  </button>
</template>
