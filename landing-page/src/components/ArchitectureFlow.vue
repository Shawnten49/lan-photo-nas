<script setup lang="ts">
import { HardDrive, Laptop, ShieldCheck, Smartphone } from "lucide-vue-next";
import { computed, onBeforeUnmount, onMounted, ref } from "vue";
import { useI18n } from "vue-i18n";

const { t } = useI18n();
const activeIndex = ref(1);
let timer: ReturnType<typeof setInterval> | undefined;

const steps = computed(() => [
  {
    title: t("arch.phone"),
    label: t("arch.phoneLabel"),
    detail: t("arch.phoneDetail"),
    icon: Smartphone,
  },
  {
    title: t("arch.computer"),
    label: t("arch.computerLabel"),
    detail: t("arch.computerDetail"),
    icon: Laptop,
  },
  {
    title: t("arch.disk"),
    label: t("arch.diskLabel"),
    detail: t("arch.diskDetail"),
    icon: HardDrive,
  },
]);

function setActive(index: number) {
  activeIndex.value = index;
  restartTimer();
}

function restartTimer() {
  if (timer) clearInterval(timer);
  timer = setInterval(() => {
    activeIndex.value = (activeIndex.value + 1) % steps.value.length;
  }, 3600);
}

onMounted(() => {
  if (!window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
    restartTimer();
  }
});

onBeforeUnmount(() => {
  if (timer) clearInterval(timer);
});
</script>

<template>
  <div class="relative overflow-hidden rounded-[28px] border border-white/10 bg-[#0a1020] p-4 shadow-lift sm:p-5">
    <div class="pointer-events-none absolute inset-0 bg-[radial-gradient(circle_at_20%_0%,rgba(99,102,241,.25),transparent_36%),radial-gradient(circle_at_90%_100%,rgba(56,189,248,.12),transparent_30%)]" />
    <div class="pointer-events-none absolute inset-0 opacity-[0.08] [background-image:linear-gradient(rgba(255,255,255,.6)_1px,transparent_1px),linear-gradient(90deg,rgba(255,255,255,.6)_1px,transparent_1px)] [background-size:34px_34px]" />

    <div class="relative mb-4 flex items-center justify-between gap-4">
      <div>
        <p class="text-[10px] font-extrabold uppercase tracking-[0.22em] text-indigo-300">{{ t("arch.eyebrow") }}</p>
        <p class="mt-1 text-sm font-bold text-white">{{ t("arch.title") }}</p>
      </div>
      <div class="flex shrink-0 items-center gap-1.5 rounded-full border border-emerald-400/20 bg-emerald-400/10 px-2.5 py-1 text-[10px] font-bold text-emerald-300">
        <span class="size-1.5 rounded-full bg-emerald-400 shadow-[0_0_8px_rgba(52,211,153,.9)]" />
        {{ t("arch.lanOnly") }}
      </div>
    </div>

    <div class="relative grid grid-cols-1 items-center gap-2 sm:grid-cols-[1fr_28px_1fr_28px_1fr] sm:gap-1">
      <template v-for="(step, index) in steps" :key="step.title">
        <button
          type="button"
          class="group relative min-w-0 rounded-2xl border p-3 text-left transition duration-300 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-400"
          :class="
            activeIndex === index
              ? 'border-white/80 bg-white text-ink shadow-[0_16px_40px_-18px_rgba(129,140,248,.7)]'
              : 'border-white/10 bg-white/[0.055] text-white hover:border-white/20 hover:bg-white/[0.08]'
          "
          :aria-pressed="activeIndex === index"
          @click="setActive(index)"
        >
          <div class="mb-3 flex items-start justify-between gap-2">
            <span
              class="grid size-8 shrink-0 place-items-center rounded-lg"
              :class="activeIndex === index ? 'bg-brand-600 text-white' : 'bg-white/10 text-indigo-200'"
            >
              <component :is="step.icon" :size="15" :stroke-width="2" />
            </span>
            <span
              class="size-1.5 shrink-0 rounded-full transition"
              :class="activeIndex === index ? 'bg-brand-600 shadow-[0_0_0_4px_rgba(79,70,229,.12)]' : 'bg-white/20'"
            />
          </div>
          <p class="truncate text-[13px] font-extrabold tracking-[-0.02em]">{{ step.title }}</p>
          <p
            class="mt-0.5 truncate text-[8px] font-extrabold uppercase tracking-[0.13em]"
            :class="activeIndex === index ? 'text-brand-600' : 'text-indigo-300'"
          >
            {{ step.label }}
          </p>
          <p class="mt-2 truncate text-[10px]" :class="activeIndex === index ? 'text-slate-500' : 'text-slate-400'">
                  {{ step.detail }}
          </p>
        </button>

        <div v-if="index < steps.length - 1" class="flex h-4 items-center justify-center sm:h-auto">
          <div class="relative h-4 w-px bg-white/20 sm:h-px sm:w-full">
            <span
              class="absolute left-1/2 top-1/2 size-1.5 -translate-x-1/2 -translate-y-1/2 rounded-full bg-indigo-300 shadow-[0_0_8px_rgba(165,180,252,.9)] motion-safe:animate-[flow-dot_1.8s_ease-in-out_infinite]"
              :style="{ animationDelay: `${index * 0.45}s` }"
            />
          </div>
        </div>
      </template>
    </div>

    <div class="relative mt-4 flex items-center justify-between border-t border-white/10 pt-3">
      <div class="flex items-center gap-1.5 text-[10px] font-medium text-slate-400">
        <ShieldCheck :size="13" class="text-emerald-400" />
        {{ t("arch.verified") }}
      </div>
      <span class="hidden text-[9px] font-bold uppercase tracking-[0.18em] text-slate-500 sm:block">{{ t("arch.click") }}</span>
    </div>
  </div>
</template>

<style scoped>
@keyframes flow-dot {
  0%,
  100% {
    opacity: 0.25;
    transform: translate(-50%, -50%) scale(0.75);
  }
  45% {
    opacity: 1;
    transform: translate(-50%, -50%) scale(1);
  }
}
</style>
