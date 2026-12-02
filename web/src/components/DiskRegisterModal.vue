<script setup lang="ts">
import {
  Check,
  HardDrive,
  LoaderCircle,
  RefreshCw,
  ScanLine,
  X,
} from "lucide-vue-next";
import { computed, ref, watch } from "vue";
import { getApiErrorMessage } from "../api/client";
import { getDiskCandidates, registerDisk } from "../api/disks";
import type { DiskCandidate, StorageDisk } from "../api/types";
import { useToast } from "../composables/useToast";
import { i18n } from "../i18n";

const props = defineProps<{
  open: boolean;
}>();

const emit = defineEmits<{
  close: [];
  registered: [disk: StorageDisk];
}>();

const toast = useToast();
const candidates = ref<DiskCandidate[]>([]);
const selectedPath = ref("");
const alias = ref("");
const loading = ref(false);
const registering = ref(false);
const error = ref("");
const selectedCandidate = computed(() =>
  candidates.value.find((candidate) => candidate.mount_path === selectedPath.value),
);

async function loadCandidates(): Promise<void> {
  loading.value = true;
  error.value = "";
  try {
    candidates.value = await getDiskCandidates();
    if (!selectedPath.value) {
      const first = candidates.value.find((item) => !item.metadata) ?? candidates.value[0];
      if (first) chooseCandidate(first);
    }
  } catch (cause) {
    error.value = getApiErrorMessage(cause);
  } finally {
    loading.value = false;
  }
}

function chooseCandidate(candidate: DiskCandidate): void {
  selectedPath.value = candidate.mount_path;
  alias.value = candidate.metadata?.disk_name ?? candidate.volume_name;
}

async function submit(): Promise<void> {
  if (!selectedCandidate.value) {
    error.value = i18n.global.t("disk.selectVolume");
    return;
  }
  if (!alias.value.trim()) {
    error.value = i18n.global.t("disk.aliasRequired");
    return;
  }
  registering.value = true;
  error.value = "";
  try {
    const disk = await registerDisk({
      mount_path: selectedCandidate.value.mount_path,
      disk_name: alias.value.trim(),
    });
    toast.success(
      i18n.global.t("disk.bound"),
      i18n.global.t("disk.boundBody", { name: disk.disk_name }),
    );
    emit("registered", disk);
    emit("close");
  } catch (cause) {
    error.value = getApiErrorMessage(cause);
  } finally {
    registering.value = false;
  }
}

watch(
  () => props.open,
  (open) => {
    if (open) {
      selectedPath.value = "";
      alias.value = "";
      error.value = "";
      void loadCandidates();
    }
  },
);
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div
        v-if="open"
        class="fixed inset-0 z-[70] grid place-items-center overflow-y-auto bg-ink/45 p-4 backdrop-blur-sm"
        @click.self="emit('close')"
      >
        <div class="w-full max-w-2xl rounded-[30px] bg-[#f7f8f4] shadow-float">
          <div class="flex items-start justify-between border-b border-black/[0.06] p-6">
            <div class="flex gap-3.5">
              <div class="grid h-11 w-11 place-items-center rounded-2xl bg-ink text-white">
                <ScanLine :size="20" />
              </div>
              <div>
                <h2 class="text-xl font-bold tracking-tight">{{ $t("disk.bindTitle") }}</h2>
                <p class="mt-1 text-xs text-black/42">{{ $t("disk.bindDescription") }}</p>
              </div>
            </div>
            <button class="rounded-full p-2 text-black/35 hover:bg-black/5" @click="emit('close')">
              <X :size="18" />
            </button>
          </div>

          <div class="p-6">
            <div class="flex items-center justify-between">
              <p class="text-xs font-bold uppercase tracking-[0.12em] text-black/40">
                {{ $t("disk.mountVolumes") }}
              </p>
              <button
                class="inline-flex items-center gap-1.5 text-xs font-semibold text-moss-700 disabled:opacity-40"
                :disabled="loading"
                @click="loadCandidates"
              >
                <RefreshCw :size="13" :class="{ 'animate-spin': loading }" />
                {{ $t("disk.rescan") }}
              </button>
            </div>

            <div v-if="loading" class="mt-4 grid min-h-40 place-items-center rounded-2xl bg-white">
              <LoaderCircle :size="22" class="animate-spin text-moss-600" />
            </div>
            <div v-else-if="candidates.length" class="mt-3 grid max-h-64 gap-2 overflow-y-auto pr-1 scrollbar-thin">
              <button
                v-for="candidate in candidates"
                :key="candidate.mount_path"
                class="flex w-full items-center gap-3 rounded-2xl border p-3.5 text-left transition"
                :class="
                  selectedPath === candidate.mount_path
                    ? 'border-moss-500 bg-moss-50 shadow-sm'
                    : 'border-black/[0.06] bg-white hover:border-black/15'
                "
                @click="chooseCandidate(candidate)"
              >
                <div
                  class="grid h-10 w-10 shrink-0 place-items-center rounded-xl"
                  :class="candidate.metadata ? 'bg-moss-100 text-moss-700' : 'bg-black/[0.045] text-black/35'"
                >
                  <HardDrive :size="17" />
                </div>
                <div class="min-w-0 flex-1">
                  <div class="flex items-center gap-2">
                    <p class="truncate text-sm font-semibold">{{ candidate.volume_name }}</p>
                    <span
                      class="rounded-full px-2 py-0.5 text-[9px] font-bold uppercase tracking-wide"
                      :class="candidate.metadata ? 'bg-moss-100 text-moss-700' : 'bg-amber-100 text-amber-700'"
                    >
                      {{ candidate.metadata ? $t("disk.recognized") : $t("disk.new") }}
                    </span>
                  </div>
                  <p class="mt-1 truncate font-mono text-[10px] text-black/34">
                    {{ candidate.mount_path }}
                  </p>
                </div>
                <Check
                  v-if="selectedPath === candidate.mount_path"
                  :size="18"
                  class="text-moss-600"
                />
              </button>
            </div>
            <div v-else class="mt-4 rounded-2xl border border-dashed border-black/10 bg-white/60 p-8 text-center">
              <HardDrive :size="24" class="mx-auto text-black/22" />
              <p class="mt-3 text-sm font-semibold text-black/55">{{ $t("disk.noVolumes") }}</p>
              <p class="mt-1 text-xs text-black/35">{{ $t("disk.connectHint") }}</p>
            </div>

            <div class="mt-5">
              <label class="text-xs font-semibold text-black/58" for="disk-alias">
                {{ $t("disk.alias") }}
              </label>
              <input
                id="disk-alias"
                v-model="alias"
                class="form-input mt-2"
                maxlength="255"
                :placeholder="$t('disk.aliasPlaceholder')"
              />
            </div>

            <p
              v-if="error"
              class="mt-3 rounded-xl bg-red-50 px-3 py-2 text-xs text-red-600"
            >
              {{ error }}
            </p>
          </div>

          <div class="flex items-center justify-end gap-2 border-t border-black/[0.06] px-6 py-4">
            <button class="soft-button" @click="emit('close')">{{ $t("common.cancel") }}</button>
            <button
              class="primary-button"
              :disabled="registering || !selectedPath || !alias.trim()"
              @click="submit"
            >
              <LoaderCircle v-if="registering" :size="16" class="animate-spin" />
              <HardDrive v-else :size="16" />
              {{ registering ? $t("disk.binding") : $t("disk.bindAction") }}
            </button>
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

