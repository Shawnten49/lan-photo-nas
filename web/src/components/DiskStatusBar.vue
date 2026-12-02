<script setup lang="ts">
import {
  Cable,
  HardDrive,
  LoaderCircle,
  RefreshCw,
  ScanLine,
  WifiOff,
} from "lucide-vue-next";
import type { StorageDisk } from "../api/types";
import { formatDate } from "../utils/format";

defineProps<{
  disks: StorageDisk[];
  loading?: boolean;
}>();

const emit = defineEmits<{
  refresh: [];
  scan: [];
}>();
</script>

<template>
  <section class="panel overflow-hidden">
    <div class="flex flex-wrap items-center justify-between gap-3 border-b border-black/[0.055] px-5 py-4 sm:px-6">
      <div>
        <p class="text-sm font-bold">{{ $t("disk.title") }}</p>
        <p class="mt-0.5 text-xs text-black/40">{{ $t("disk.statusHint") }}</p>
      </div>
      <div class="flex items-center gap-2">
        <button
          class="soft-button !h-9 !px-3"
          :disabled="loading"
          :title="$t('disk.refresh')"
          @click="emit('refresh')"
        >
          <RefreshCw :size="15" :class="{ 'animate-spin': loading }" />
          <span class="hidden sm:inline">{{ $t("common.refresh") }}</span>
        </button>
        <button class="primary-button !h-9 !px-3.5 !py-0" @click="emit('scan')">
          <ScanLine :size="15" />
          {{ $t("disk.scanNew") }}
        </button>
      </div>
    </div>

    <div v-if="disks.length" class="grid gap-px bg-black/[0.055] sm:grid-cols-2 xl:grid-cols-3">
      <article
        v-for="disk in disks"
        :key="disk.disk_uuid"
        class="min-w-0 bg-white/95 p-5"
      >
        <div class="flex items-start gap-3">
          <div
            class="grid h-10 w-10 shrink-0 place-items-center rounded-2xl"
            :class="disk.is_online ? 'bg-moss-100 text-moss-700' : 'bg-black/[0.045] text-black/28'"
          >
            <HardDrive :size="18" />
          </div>
          <div class="min-w-0 flex-1">
            <div class="flex items-center gap-2">
              <span
                class="h-2 w-2 shrink-0 rounded-full"
                :class="disk.is_online ? 'bg-emerald-500 shadow-[0_0_0_4px_rgba(16,185,129,0.1)]' : 'bg-red-400'"
              />
              <p class="truncate text-sm font-bold">{{ disk.disk_name }}</p>
            </div>
            <p class="mt-1 truncate font-mono text-[10px] text-black/36">
              {{ disk.mount_path ?? $t("disk.notMounted") }}
            </p>
          </div>
        </div>
        <div class="mt-4 flex items-center justify-between text-[11px]">
          <span
            class="inline-flex items-center gap-1.5 font-medium"
            :class="disk.is_online ? 'text-emerald-700' : 'text-black/35'"
          >
            <Cable v-if="disk.is_online" :size="13" />
            <WifiOff v-else :size="13" />
            {{ disk.is_online ? $t("disk.mounted") : $t("common.notConnected") }}
          </span>
          <span class="text-black/34">
            {{ $t("disk.lastSeen", { date: formatDate(disk.last_seen_at, true) }) }}
          </span>
        </div>
      </article>
    </div>

    <div v-else class="flex min-h-32 items-center justify-center gap-3 px-6 py-10 text-sm text-black/38">
      <LoaderCircle v-if="loading" :size="18" class="animate-spin" />
      <HardDrive v-else :size="18" />
      {{ loading ? $t("disk.scanning") : $t("disk.none") }}
    </div>
  </section>
</template>

