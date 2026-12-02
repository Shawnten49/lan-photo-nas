<script setup lang="ts">
import {
  AlertTriangle,
  CheckCircle2,
  CircleDashed,
  LoaderCircle,
  RotateCcw,
} from "lucide-vue-next";
import { computed } from "vue";
import { useI18n } from "vue-i18n";
import type { AdminJob } from "../api/types";
import { formatNumber } from "../utils/format";

const props = defineProps<{
  job: AdminJob | null;
  polling?: boolean;
}>();
const { t } = useI18n();

const duplicates = computed(() => {
  const value = props.job?.result?.duplicates;
  return typeof value === "number" ? value : 0;
});

const errorPreview = computed(() => {
  const errors = props.job?.result?.errors;
  if (!Array.isArray(errors) || !errors.length) return null;
  const first = errors[0];
  if (first && typeof first === "object" && "error" in first) {
    return String(first.error);
  }
  return null;
});
const statusText = computed(() => {
  const status = props.job?.status;
  if (status === "queued") return t("job.queued");
  if (status === "running") return t("job.running");
  if (status === "completed") return t("job.completed");
  if (status === "completed_with_errors") return t("job.partial");
  if (status === "cancelled") return t("job.cancelled");
  return t("job.failed");
});
</script>

<template>
  <section v-if="job" class="panel p-5 sm:p-6">
    <div class="flex flex-wrap items-start justify-between gap-4">
      <div class="flex items-center gap-3">
        <div
          class="grid h-10 w-10 place-items-center rounded-2xl"
          :class="{
            'bg-moss-100 text-moss-700': job.status === 'completed',
            'bg-amber-100 text-amber-700': job.status === 'completed_with_errors',
            'bg-red-50 text-red-600': job.status === 'failed',
            'bg-sky-50 text-sky-700': job.status === 'running' || job.status === 'queued',
          }"
        >
          <LoaderCircle
            v-if="job.status === 'running' || job.status === 'queued' || polling"
            :size="19"
            class="animate-spin"
          />
          <CheckCircle2 v-else-if="job.status === 'completed'" :size="19" />
          <AlertTriangle v-else-if="job.status === 'completed_with_errors'" :size="19" />
          <RotateCcw v-else :size="19" />
        </div>
        <div>
          <p class="text-sm font-bold">
            {{ statusText }}
          </p>
          <p class="mt-1 max-w-lg truncate text-[11px] text-black/38">
            {{ job.current_path ?? job.error_message ?? job.job_id }}
          </p>
        </div>
      </div>
      <span class="text-2xl font-bold tracking-[-0.04em]">
        {{ job.progress_percent.toFixed(0) }}%
      </span>
    </div>

    <div class="mt-5 h-2 overflow-hidden rounded-full bg-black/[0.055]">
      <div
        class="h-full rounded-full bg-moss-500 transition-all duration-500"
        :style="{ width: `${job.progress_percent}%` }"
      />
    </div>

    <div class="mt-5 grid grid-cols-2 gap-2 sm:grid-cols-4">
      <div class="rounded-2xl bg-black/[0.035] p-3">
        <p class="text-[9px] font-bold uppercase tracking-wide text-black/32">{{ t("job.found") }}</p>
        <p class="mt-1 text-lg font-bold">{{ formatNumber(job.total_items) }}</p>
      </div>
      <div class="rounded-2xl bg-moss-50 p-3">
        <p class="text-[9px] font-bold uppercase tracking-wide text-moss-600/60">{{ t("job.success") }}</p>
        <p class="mt-1 text-lg font-bold text-moss-700">{{ formatNumber(job.succeeded_items) }}</p>
      </div>
      <div class="rounded-2xl bg-[#edece5] p-3">
        <p class="text-[9px] font-bold uppercase tracking-wide text-black/32">{{ t("job.duplicates") }}</p>
        <p class="mt-1 text-lg font-bold">{{ formatNumber(duplicates) }}</p>
      </div>
      <div class="rounded-2xl bg-red-50/70 p-3">
        <p class="text-[9px] font-bold uppercase tracking-wide text-red-500/60">{{ t("job.failedItems") }}</p>
        <p class="mt-1 text-lg font-bold text-red-600">{{ formatNumber(job.failed_items) }}</p>
      </div>
    </div>

    <p v-if="errorPreview" class="mt-3 rounded-xl bg-red-50 px-3 py-2 text-[11px] text-red-600">
      {{ errorPreview }}
    </p>
    <p v-if="!job.total_items && job.status === 'queued'" class="mt-3 flex items-center gap-2 text-[11px] text-black/35">
      <CircleDashed :size="13" />
      {{ t("job.waitingScanner") }}
    </p>
  </section>
</template>

