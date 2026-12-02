<script setup lang="ts">
import {
  ArrowRight,
  DatabaseBackup,
  FolderSearch,
  HardDrive,
  Info,
  LoaderCircle,
  ShieldCheck,
} from "lucide-vue-next";
import { computed, onMounted, ref } from "vue";
import { RouterLink } from "vue-router";
import { useI18n } from "vue-i18n";
import { startLegacyScan } from "../api/admin";
import { listFamilyUsers } from "../api/auth";
import { getApiErrorMessage } from "../api/client";
import type { AdminJob, FamilyUser } from "../api/types";
import JobProgressCard from "../components/JobProgressCard.vue";
import PageHeader from "../components/PageHeader.vue";
import { useJobPolling } from "../composables/useJobPolling";
import { useToast } from "../composables/useToast";
import { useNasStore } from "../stores/nas";
import { useAuthStore } from "../stores/auth";

const store = useNasStore();
const auth = useAuthStore();
const toast = useToast();
const { t } = useI18n();
const path = ref("");
const members = ref<FamilyUser[]>([]);
const selectedUserId = ref<number>(auth.state.user?.id ?? 0);
const starting = ref(false);
const error = ref("");
const { job, poll, polling, reset } = useJobPolling(850);

const canScan = computed(() => path.value.trim().length > 0 && !starting.value);
const isFinished = computed(
  () =>
    job.value?.status === "completed" ||
    job.value?.status === "completed_with_errors",
);

async function scan(): Promise<void> {
  const normalized = path.value.trim();
  if (!normalized) return;
  starting.value = true;
  error.value = "";
  reset();
  try {
    const created = await startLegacyScan(normalized, selectedUserId.value);
    reset(created);
    await poll(created.job_id, async (finished: AdminJob) => {
      await store.loadStats(selectedUserId.value);
      if (finished.status === "completed") {
        toast.success(
          t("legacy.complete"),
          t("legacy.completeBody", {
            succeeded: finished.succeeded_items,
            duplicates: String(finished.result?.duplicates ?? 0),
          }),
        );
      } else if (finished.status === "completed_with_errors") {
        toast.info(
          t("legacy.partial"),
          t("legacy.partialBody", {
            succeeded: finished.succeeded_items,
            failed: finished.failed_items,
          }),
        );
      } else if (finished.status === "failed") {
        toast.error(t("legacy.failed"), t("legacy.failedHint"));
      }
    });
  } catch (cause) {
    error.value = getApiErrorMessage(cause);
  } finally {
    starting.value = false;
  }
}

onMounted(async () => {
  members.value = await listFamilyUsers();
});
</script>

<template>
  <div class="mx-auto max-w-[1280px] px-4 pb-16 pt-7 sm:px-7 sm:pt-9 lg:px-10 lg:pt-12">
    <PageHeader
      :eyebrow="t('legacy.eyebrow')"
      :title="t('legacy.title')"
      :description="t('legacy.description')"
    >
      <RouterLink to="/gallery" class="soft-button">
        {{ t("legacy.backTimeline") }}
        <ArrowRight :size="14" />
      </RouterLink>
    </PageHeader>

    <section class="mt-8 grid gap-4 lg:grid-cols-[minmax(0,1fr)_330px]">
      <div class="panel p-5 sm:p-7">
        <div class="flex items-start gap-3">
          <div class="grid h-11 w-11 shrink-0 place-items-center rounded-2xl bg-ink text-white">
            <FolderSearch :size="20" />
          </div>
          <div>
            <h2 class="text-lg font-bold tracking-tight">{{ t("legacy.path") }}</h2>
            <p class="mt-1 text-xs leading-relaxed text-black/40">
              {{ t("legacy.pathHint") }}
            </p>
          </div>
        </div>

        <label class="mt-6 block text-xs font-semibold text-black/58" for="legacy-path">
          {{ t("legacy.pathLabel") }}
        </label>
        <label class="mt-4 block">
          <span class="text-xs font-semibold text-black/55">{{ t("legacy.owner") }}</span>
          <select v-model="selectedUserId" class="form-input mt-2">
            <option v-for="member in members" :key="member.id" :value="member.id">
              {{ member.display_name }} · @{{ member.username }}
            </option>
          </select>
        </label>
        <div class="mt-2 flex flex-col gap-2 sm:flex-row">
          <div class="relative min-w-0 flex-1">
            <HardDrive
              :size="16"
              class="pointer-events-none absolute left-4 top-1/2 -translate-y-1/2 text-black/25"
            />
            <input
              id="legacy-path"
              v-model="path"
              class="form-input !pl-11 font-mono !text-[12px]"
              placeholder="/Users/you/Pictures/OldLibrary"
              autocomplete="off"
              spellcheck="false"
              @keyup.enter="canScan && scan()"
            />
          </div>
          <button
            class="primary-button shrink-0 sm:min-w-36"
            :disabled="!canScan"
            @click="scan"
          >
            <LoaderCircle v-if="starting" :size="16" class="animate-spin" />
            <DatabaseBackup v-else :size="16" />
            {{ starting ? t("common.loading") : t("legacy.scan") }}
          </button>
        </div>

        <div class="mt-3 flex flex-wrap gap-2">
          <span class="rounded-full bg-black/[0.035] px-3 py-1.5 text-[10px] text-black/38">
          {{ t("legacy.pathExample") }}
          </span>
          <span class="rounded-full bg-black/[0.035] px-3 py-1.5 text-[10px] text-black/38">
          {{ t("legacy.diskExample") }}
          </span>
        </div>

        <p v-if="error" class="mt-4 rounded-xl bg-red-50 px-3 py-2 text-xs text-red-600">
          {{ error }}
        </p>

        <div class="mt-6 rounded-2xl bg-[#ecece5] p-4">
          <div class="flex items-start gap-2.5">
            <Info :size="16" class="mt-0.5 shrink-0 text-black/38" />
            <p class="text-[11px] leading-relaxed text-black/48">
              {{ t("legacy.legacyPathHint") }}
            </p>
          </div>
        </div>
      </div>

      <aside class="panel self-start bg-[#17201c] p-6 text-white">
        <p class="text-[10px] font-bold uppercase tracking-[0.18em] text-white/32">
          {{ t("legacy.safeImport") }}
        </p>
        <div class="mt-6 space-y-5">
          <div class="flex gap-3">
            <span class="grid h-7 w-7 shrink-0 place-items-center rounded-full bg-white/10 text-[10px] font-bold">1</span>
            <div>
              <p class="text-sm font-semibold">{{ t("legacy.batchTitle") }}</p>
              <p class="mt-1 text-[11px] leading-relaxed text-white/38">{{ t("legacy.batchBody") }}</p>
            </div>
          </div>
          <div class="flex gap-3">
            <span class="grid h-7 w-7 shrink-0 place-items-center rounded-full bg-white/10 text-[10px] font-bold">2</span>
            <div>
              <p class="text-sm font-semibold">{{ t("legacy.dedupeTitle") }}</p>
              <p class="mt-1 text-[11px] leading-relaxed text-white/38">{{ t("legacy.dedupeBody") }}</p>
            </div>
          </div>
          <div class="flex gap-3">
            <span class="grid h-7 w-7 shrink-0 place-items-center rounded-full bg-white/10 text-[10px] font-bold">3</span>
            <div>
              <p class="text-sm font-semibold">{{ t("legacy.thumbnailTitle") }}</p>
              <p class="mt-1 text-[11px] leading-relaxed text-white/38">{{ t("legacy.thumbnailBody") }}</p>
            </div>
          </div>
        </div>
        <div class="mt-7 flex items-center gap-2 border-t border-white/10 pt-4 text-[10px] text-white/34">
          <ShieldCheck :size="14" />
          {{ t("legacy.safeTitle") }}
        </div>
      </aside>
    </section>

    <section class="mt-5">
      <JobProgressCard :job="job" :polling="polling" />
      <div v-if="!job" class="panel mt-1 flex min-h-36 items-center justify-center px-6 text-center">
        <div>
          <DatabaseBackup :size="24" class="mx-auto text-black/20" />
          <p class="mt-3 text-xs font-semibold text-black/45">{{ t("legacy.realtimeHint") }}</p>
        </div>
      </div>
      <div v-if="isFinished" class="mt-4 flex justify-end">
        <RouterLink to="/gallery" class="primary-button">
          {{ t("legacy.viewTimeline") }}
          <ArrowRight :size="15" />
        </RouterLink>
      </div>
    </section>
  </div>
</template>

