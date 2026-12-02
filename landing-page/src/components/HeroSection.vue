<script setup lang="ts">
import { ArrowDown, Check, Database, ShieldCheck } from "lucide-vue-next";
import { computed } from "vue";
import { useI18n } from "vue-i18n";
import ArchitectureFlow from "./ArchitectureFlow.vue";
import ProductShells from "./ProductShells.vue";

const { t } = useI18n();
const proofPoints = computed(() => [
  t("hero.point1"),
  t("hero.point2"),
  t("hero.point3"),
]);
</script>

<template>
  <section id="top" class="relative overflow-hidden bg-[#fbfcff] pb-20 pt-12 sm:pb-24 sm:pt-16 lg:pb-28 lg:pt-20">
    <div class="pointer-events-none absolute inset-x-0 top-0 h-[720px] bg-[radial-gradient(circle_at_78%_18%,rgba(99,102,241,.13),transparent_32%),radial-gradient(circle_at_8%_14%,rgba(129,140,248,.10),transparent_26%)]" />
    <div class="pointer-events-none absolute left-0 top-0 h-[620px] w-[56%] bg-hero-grid bg-[size:48px_48px] [mask-image:linear-gradient(to_bottom,black,transparent)]" />
    <div class="pointer-events-none absolute left-[7%] top-24 size-2 rounded-full bg-brand-300 shadow-[0_0_0_8px_rgba(199,210,254,.25)]" />
    <div class="pointer-events-none absolute right-[4%] top-[360px] size-1.5 rounded-full bg-brand-400" />

    <div class="site-container relative grid items-center gap-14 lg:grid-cols-[0.9fr_1.1fr] lg:gap-10 xl:gap-16">
      <div class="relative z-10 lg:pb-5">
        <div class="mb-6 inline-flex items-center gap-2 rounded-full border border-brand-100 bg-white/85 px-3.5 py-2 text-[11px] font-bold text-brand-700 shadow-sm backdrop-blur">
          <ShieldCheck :size="14" :stroke-width="2.3" />
          {{ t("hero.eyebrow") }}
          <span class="size-1 rounded-full bg-brand-400" />
          <span class="text-slate-500">v1.0</span>
        </div>

        <h1 class="max-w-[680px] text-balance text-[40px] font-extrabold leading-[1.08] tracking-[-0.055em] text-ink sm:text-[50px] lg:text-[44px] xl:text-[52px]">
          {{ t("hero.title1") }}<br class="hidden sm:block" />
          {{ t("hero.title2") }}<span class="relative mx-1 inline-block text-brand-600">
            {{ t("hero.title3") }}
            <svg class="absolute -bottom-1 left-0 w-full text-brand-200" viewBox="0 0 120 10" fill="none" aria-hidden="true">
              <path d="M2 7C28 2 68 2 118 5" stroke="currentColor" stroke-width="5" stroke-linecap="round" />
            </svg>
          </span>{{ t("hero.title4") }}<br class="hidden sm:block" />
          {{ t("hero.title5") }}
        </h1>

        <p class="mt-6 max-w-[620px] text-pretty text-[15px] font-medium leading-7 text-slate-600 sm:text-[17px] sm:leading-8">
          <span class="font-bold text-slate-800">{{ t("hero.proof1") }}</span>
          <span class="mx-2 text-slate-300">·</span>
          {{ t("hero.proof2") }}
          <span class="mx-2 text-slate-300">·</span>
          {{ t("hero.proof3") }}
          <span class="mx-2 text-slate-300">·</span>
          {{ t("hero.proof4") }}
        </p>

        <div class="mt-8 flex flex-col gap-3 sm:flex-row sm:items-center">
          <a href="#download" class="button-primary group min-h-12 px-6">
            <ArrowDown :size="17" class="transition group-hover:translate-y-0.5" />
            {{ t("hero.download") }}
          </a>
          <a href="#pricing" class="button-secondary group min-h-12 px-6">
            {{ t("hero.buy") }}
            <span class="rounded-md bg-brand-50 px-1.5 py-0.5 text-xs font-extrabold text-brand-700 transition group-hover:bg-brand-100">{{ t("pricing.price") }}</span>
          </a>
        </div>

        <div class="mt-7 flex flex-wrap items-center gap-x-5 gap-y-2.5">
          <div v-for="point in proofPoints" :key="point" class="flex items-center gap-1.5 text-[12px] font-semibold text-slate-500">
            <span class="grid size-4 place-items-center rounded-full bg-emerald-50 text-emerald-600">
              <Check :size="10" :stroke-width="3" />
            </span>
            {{ point }}
          </div>
        </div>
      </div>

      <div class="relative z-0 lg:pl-2">
        <div class="absolute -left-10 top-1/3 hidden h-[65%] w-20 rounded-full bg-brand-200/30 blur-3xl lg:block" />
        <ArchitectureFlow class="relative z-10 mx-1 sm:mx-4 lg:mx-0" />

        <div class="relative -mt-3 px-5 sm:-mt-4 sm:px-9 lg:px-5">
          <ProductShells />
        </div>

        <div class="absolute -right-1 top-[43%] z-20 hidden rounded-xl border border-white bg-white/90 px-3 py-2 shadow-card backdrop-blur sm:block lg:-right-3">
          <div class="flex items-center gap-2">
            <span class="grid size-7 place-items-center rounded-lg bg-emerald-50 text-emerald-600">
              <Database :size="14" />
            </span>
            <div>
              <p class="text-[9px] font-extrabold text-ink">{{ t("hero.diskOffline") }}</p>
              <p class="text-[8px] text-slate-400">{{ t("hero.thumbnailStill") }}</p>
            </div>
          </div>
        </div>
      </div>
    </div>
  </section>
</template>
