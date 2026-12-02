<script setup lang="ts">
import { Check, GitMerge, LoaderCircle, X } from "lucide-vue-next";
import { ref, watch } from "vue";
import type { FaceCluster } from "../api/types";
import FaceAvatar from "./FaceAvatar.vue";

const props = defineProps<{
  open: boolean;
  clusters: FaceCluster[];
  busy: boolean;
}>();

const emit = defineEmits<{
  close: [];
  confirm: [targetClusterId: number];
}>();

const targetId = ref<number | null>(null);

watch(
  () => props.open,
  (open) => {
    if (!open) return;
    targetId.value = props.clusters[0]?.id ?? null;
  },
);
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div
        v-if="open"
        class="fixed inset-0 z-[86] grid place-items-center overflow-y-auto bg-ink/55 p-4 backdrop-blur-sm"
        @click.self="emit('close')"
      >
        <section class="w-full max-w-xl overflow-hidden rounded-[30px] bg-[#f8f9f5] shadow-float">
          <header class="flex items-start gap-4 border-b border-black/[0.06] px-6 py-5">
            <div class="grid h-11 w-11 shrink-0 place-items-center rounded-2xl bg-ink text-white">
              <GitMerge :size="20" />
            </div>
            <div class="min-w-0 flex-1">
              <h2 class="text-xl font-bold tracking-tight">{{ $t("people.mergeTitle") }}</h2>
              <p class="mt-1 text-xs leading-relaxed text-black/42">
                {{ $t("people.mergeDescription") }}
              </p>
            </div>
            <button
              type="button"
              class="rounded-full p-2 text-black/35 hover:bg-black/5"
              :aria-label="$t('common.close')"
              @click="emit('close')"
            >
              <X :size="18" />
            </button>
          </header>

          <div class="max-h-[60vh] overflow-y-auto p-5 scrollbar-thin">
            <button
              v-for="cluster in clusters"
              :key="cluster.id"
              type="button"
              class="mb-2 flex w-full items-center gap-3 rounded-[22px] border p-3 text-left transition"
              :class="
                targetId === cluster.id
                  ? 'border-moss-500 bg-moss-50 shadow-sm'
                  : 'border-black/[0.07] bg-white hover:border-black/15'
              "
              @click="targetId = cluster.id"
            >
              <FaceAvatar
                :src="cluster.cover_thumb_url"
                :avatar-src="cluster.avatar_url"
                :image-width="cluster.cover_width"
                :image-height="cluster.cover_height"
                :bbox="cluster"
                :size="52"
                :alt="cluster.name"
              />
              <div class="min-w-0 flex-1">
                <p class="truncate text-sm font-bold">{{ cluster.name }}</p>
                <p class="mt-1 text-[11px] text-black/40">
                  {{ $t("people.photoCount", { count: cluster.face_count }) }}
                </p>
              </div>
              <span
                class="grid h-7 w-7 place-items-center rounded-full border-2"
                :class="
                  targetId === cluster.id
                    ? 'border-moss-500 bg-moss-500 text-white'
                    : 'border-black/15 text-transparent'
                "
              >
                <Check :size="14" :stroke-width="3" />
              </span>
            </button>
          </div>

          <footer class="flex justify-end gap-2 border-t border-black/[0.06] px-6 py-4">
            <button class="soft-button" @click="emit('close')">{{ $t("common.cancel") }}</button>
            <button
              class="primary-button"
              :disabled="busy || targetId == null"
              @click="targetId != null && emit('confirm', targetId)"
            >
              <LoaderCircle v-if="busy" :size="15" class="animate-spin" />
              <GitMerge v-else :size="15" />
              {{ busy ? $t("people.merging") : $t("people.confirmMerge") }}
            </button>
          </footer>
        </section>
      </div>
    </Transition>
  </Teleport>
</template>
