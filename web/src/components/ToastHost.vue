<script setup lang="ts">
import { AlertCircle, CheckCircle2, Info, X } from "lucide-vue-next";
import { useToast } from "../composables/useToast";

const toast = useToast();
const icons = {
  success: CheckCircle2,
  error: AlertCircle,
  info: Info,
};
</script>

<template>
  <div
    class="pointer-events-none fixed right-4 top-4 z-[90] flex w-[min(360px,calc(100vw-2rem))] flex-col gap-2"
  >
    <TransitionGroup name="toast">
      <div
        v-for="item in toast.state.items"
        :key="item.id"
        class="pointer-events-auto flex items-start gap-3 rounded-2xl border border-black/[0.07] bg-white/95 p-3.5 shadow-float backdrop-blur"
      >
        <component
          :is="icons[item.tone]"
          :size="19"
          class="mt-0.5 shrink-0"
          :class="{
            'text-emerald-600': item.tone === 'success',
            'text-red-500': item.tone === 'error',
            'text-sky-600': item.tone === 'info',
          }"
        />
        <div class="min-w-0 flex-1">
          <p class="text-sm font-semibold">{{ item.title }}</p>
          <p v-if="item.message" class="mt-1 text-xs leading-relaxed text-black/48">
            {{ item.message }}
          </p>
        </div>
        <button
          class="rounded-full p-1 text-black/30 hover:bg-black/5 hover:text-black/60"
          @click="toast.dismiss(item.id)"
        >
          <X :size="15" />
        </button>
      </div>
    </TransitionGroup>
  </div>
</template>

<style scoped>
.toast-enter-active,
.toast-leave-active {
  transition: all 180ms ease;
}
.toast-enter-from,
.toast-leave-to {
  opacity: 0;
  transform: translateY(-8px);
}
</style>

