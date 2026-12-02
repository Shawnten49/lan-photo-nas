<script setup lang="ts">
import {
  AlertTriangle,
  CheckCircle2,
  HardDrive,
  LoaderCircle,
  MoveRight,
  ShieldCheck,
  X,
} from "lucide-vue-next";
import { computed, ref, watch } from "vue";
import { getApiErrorMessage } from "../api/client";
import { startMigration } from "../api/admin";
import type { AdminJob, MediaItem, StorageDisk } from "../api/types";
import { useJobPolling } from "../composables/useJobPolling";
import { formatBytes, formatNumber } from "../utils/format";
import { i18n } from "../i18n";

const props = defineProps<{
  open: boolean;
  items: MediaItem[];
  disks: StorageDisk[];
  folderName?: string | null;
  userId?: number | null;
}>();

const emit = defineEmits<{
  close: [];
  finished: [job: AdminJob];
}>();

const selectedDisk = ref("");
const starting = ref(false);
const error = ref("");
const job = useJobPolling(750);
const onlineDisks = computed(() => props.disks.filter((disk) => disk.is_online));
const migratableItems = computed(() =>
  props.items.filter((item) => item.storage_type === "mac_local"),
);
const totalBytes = computed(() =>
  migratableItems.value.reduce((total, item) => total + item.file_size, 0),
);
const active = computed(
  () => job.job.value?.status === "queued" || job.job.value?.status === "running",
);

watch(
  () => props.open,
  (open) => {
    if (!open) return;
    error.value = "";
    starting.value = false;
    job.reset();
    selectedDisk.value = onlineDisks.value[0]?.disk_uuid ?? "";
  },
);

async function run(): Promise<void> {
  if (!selectedDisk.value) {
    error.value = i18n.global.t("disk.selectVolume");
    return;
  }
  if (!migratableItems.value.length) {
    error.value = i18n.global.t("migration.localOnly");
    return;
  }
  starting.value = true;
  error.value = "";
  try {
    const created = await startMigration({
      disk_uuid: selectedDisk.value,
      ...(props.userId ? { user_id: props.userId } : {}),
      ...(props.folderName
        ? { folder_name: props.folderName }
        : { media_ids: migratableItems.value.map((item) => item.id) }),
    });
    job.reset(created);
    await job.poll(created.job_id, (finished) => {
      emit("finished", finished);
    });
  } catch (cause) {
    error.value = getApiErrorMessage(cause);
  } finally {
    starting.value = false;
  }
}

function close(): void {
  if (active.value) return;
  emit("close");
}
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div
        v-if="open"
        class="fixed inset-0 z-[72] grid place-items-center overflow-y-auto bg-ink/45 p-4 backdrop-blur-sm"
        @click.self="close"
      >
        <div class="w-full max-w-xl rounded-[30px] bg-[#f8f9f5] shadow-float">
          <div class="flex items-start justify-between border-b border-black/[0.055] p-6">
            <div class="flex gap-3.5">
              <div class="grid h-11 w-11 place-items-center rounded-2xl bg-ink text-white">
                <MoveRight :size="20" />
              </div>
              <div>
                <h2 class="text-xl font-bold tracking-tight">{{ $t("migration.title") }}</h2>
                <p class="mt-1 text-xs text-black/42">{{ $t("migration.description") }}</p>
              </div>
            </div>
            <button
              class="rounded-full p-2 text-black/35 hover:bg-black/5 disabled:opacity-20"
              :disabled="active"
              @click="close"
            >
              <X :size="18" />
            </button>
          </div>

          <div class="p-6">
            <template v-if="!job.job.value">
              <div class="grid grid-cols-2 gap-3">
                <div class="rounded-2xl bg-white p-4">
                  <p class="text-[10px] font-bold uppercase tracking-wide text-black/30">{{ $t("migration.selectedMedia") }}</p>
                  <p class="mt-1 text-2xl font-bold">{{ formatNumber(migratableItems.length) }}</p>
                  <p class="mt-1 text-[10px] text-black/32">{{ $t("migration.localOnly") }}</p>
                </div>
                <div class="rounded-2xl bg-[#ecebe4] p-4">
                  <p class="text-[10px] font-bold uppercase tracking-wide text-black/30">{{ $t("migration.estimatedRelease") }}</p>
                  <p class="mt-1 text-2xl font-bold">{{ formatBytes(totalBytes) }}</p>
                  <p class="mt-1 text-[10px] text-black/32">{{ $t("migration.thumbnailStays") }}</p>
                </div>
              </div>

              <p class="mt-6 text-xs font-semibold text-black/58">{{ $t("migration.targetDisk") }}</p>
              <div v-if="onlineDisks.length" class="mt-2 grid gap-2">
                <label
                  v-for="disk in onlineDisks"
                  :key="disk.disk_uuid"
                  class="flex cursor-pointer items-center gap-3 rounded-2xl border p-3.5 transition"
                  :class="
                    selectedDisk === disk.disk_uuid
                      ? 'border-moss-500 bg-moss-50'
                      : 'border-black/[0.06] bg-white hover:border-black/15'
                  "
                >
                  <input v-model="selectedDisk" type="radio" :value="disk.disk_uuid" class="sr-only" />
                  <div class="grid h-10 w-10 place-items-center rounded-xl bg-moss-100 text-moss-700">
                    <HardDrive :size="18" />
                  </div>
                  <div class="min-w-0 flex-1">
                    <p class="truncate text-sm font-semibold">{{ disk.disk_name }}</p>
                    <p class="mt-1 truncate font-mono text-[10px] text-black/34">{{ disk.mount_path }}</p>
                  </div>
                  <span class="h-2.5 w-2.5 rounded-full bg-emerald-500" />
                </label>
              </div>
              <div v-else class="mt-2 rounded-2xl border border-dashed border-black/10 bg-white p-6 text-center">
                <AlertTriangle :size="22" class="mx-auto text-amber-500" />
                <p class="mt-2 text-sm font-semibold">{{ $t("migration.noOnlineDisk") }}</p>
                <p class="mt-1 text-xs text-black/38">{{ $t("migration.connectFirst") }}</p>
              </div>

              <div class="mt-5 flex items-start gap-2 rounded-2xl bg-moss-50 p-3.5 text-[11px] leading-relaxed text-moss-700">
                <ShieldCheck :size="16" class="mt-0.5 shrink-0" />
                {{ $t("migration.warning") }}
              </div>
            </template>

            <template v-else>
              <div class="flex items-center justify-between">
                <div class="flex items-center gap-3">
                  <div
                    class="grid h-11 w-11 place-items-center rounded-2xl"
                    :class="
                      job.job.value.status === 'completed'
                        ? 'bg-moss-100 text-moss-700'
                        : job.job.value.status === 'failed'
                          ? 'bg-red-50 text-red-600'
                          : 'bg-sky-50 text-sky-700'
                    "
                  >
                    <CheckCircle2 v-if="job.job.value.status === 'completed'" :size="21" />
                    <AlertTriangle v-else-if="job.job.value.status === 'failed'" :size="21" />
                    <LoaderCircle v-else :size="21" class="animate-spin" />
                  </div>
                  <div>
                    <p class="text-sm font-bold">
                      {{
                        job.job.value.status === "completed"
                          ? $t("migration.completed")
                          : job.job.value.status === "completed_with_errors"
                            ? $t("migration.partial")
                            : job.job.value.status === "failed"
                              ? $t("migration.failed")
                              : $t("migration.running")
                      }}
                    </p>
                    <p class="mt-1 max-w-md truncate text-[10px] text-black/35">
                      {{ job.job.value.current_path ?? job.job.value.job_id }}
                    </p>
                  </div>
                </div>
                <span class="text-3xl font-bold tracking-[-0.04em]">
                  {{ job.job.value.progress_percent.toFixed(0) }}%
                </span>
              </div>

              <div class="mt-5 h-2.5 overflow-hidden rounded-full bg-black/[0.055]">
                <div
                  class="h-full rounded-full bg-moss-500 transition-all duration-500"
                  :style="{ width: `${job.job.value.progress_percent}%` }"
                />
              </div>

              <div class="mt-5 grid grid-cols-3 gap-2">
                <div class="rounded-2xl bg-white p-3 text-center">
                  <p class="text-[9px] uppercase tracking-wide text-black/30">{{ $t("migration.processed") }}</p>
                  <p class="mt-1 text-lg font-bold">{{ job.job.value.processed_items }}</p>
                </div>
                <div class="rounded-2xl bg-moss-50 p-3 text-center">
                  <p class="text-[9px] uppercase tracking-wide text-moss-600">{{ $t("migration.success") }}</p>
                  <p class="mt-1 text-lg font-bold text-moss-700">{{ job.job.value.succeeded_items }}</p>
                </div>
                <div class="rounded-2xl bg-red-50 p-3 text-center">
                  <p class="text-[9px] uppercase tracking-wide text-red-400">{{ $t("migration.failedShort") }}</p>
                  <p class="mt-1 text-lg font-bold text-red-600">{{ job.job.value.failed_items }}</p>
                </div>
              </div>
              <div class="mt-4 space-y-1">
                <p v-if="job.job.value.error_message" class="text-xs text-red-600">
                  {{ job.job.value.error_message }}
                </p>
                <p v-if="job.job.value.status === 'completed'" class="text-xs text-moss-700">
                  {{ $t("migration.successBody") }}
                </p>
              </div>
            </template>

            <p v-if="error" class="mt-4 rounded-xl bg-red-50 px-3 py-2 text-xs text-red-600">
              {{ error }}
            </p>
          </div>

          <div class="flex items-center justify-end gap-2 border-t border-black/[0.055] px-6 py-4">
            <button class="soft-button" :disabled="active" @click="close">
              {{ job.job.value ? $t("common.close") : $t("common.cancel") }}
            </button>
            <button
              v-if="!job.job.value"
              class="primary-button"
              :disabled="starting || !selectedDisk || !migratableItems.length"
              @click="run"
            >
              <LoaderCircle v-if="starting" :size="16" class="animate-spin" />
              <MoveRight v-else :size="16" />
              {{ starting ? $t("migration.starting") : $t("migration.start") }}
            </button>
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

