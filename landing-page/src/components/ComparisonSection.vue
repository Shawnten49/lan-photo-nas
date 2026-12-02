<script setup lang="ts">
import { Check, Cloud, ServerCog, ShieldCheck, Sparkles } from "lucide-vue-next";
import { computed } from "vue";
import { useI18n } from "vue-i18n";

const { t } = useI18n();
const rows = computed(() => [
  {
    label: t("compare.cost"),
    icon: "¥",
    cloud: t("compare.cloudCost"),
    nas: t("compare.nasCost"),
    lan: t("compare.lanCost"),
  },
  {
    label: t("compare.speed"),
    icon: "↗",
    cloud: t("compare.cloudSpeed"),
    nas: t("compare.nasSpeed"),
    lan: t("compare.lanSpeed"),
  },
  {
    label: t("compare.privacy"),
    icon: "◎",
    cloud: t("compare.cloudPrivacy"),
    nas: t("compare.nasPrivacy"),
    lan: t("compare.lanPrivacy"),
  },
  {
    label: t("compare.cold"),
    icon: "▤",
    cloud: t("compare.cloudCold"),
    nas: t("compare.nasCold"),
    lan: t("compare.lanCold"),
  },
]);
</script>

<template>
  <section id="compare" class="relative overflow-hidden bg-[#f7f8fc] py-24 sm:py-28 lg:py-32">
    <div class="pointer-events-none absolute -left-40 top-20 size-[420px] rounded-full bg-indigo-200/25 blur-3xl" />
    <div class="pointer-events-none absolute -right-36 bottom-10 size-[360px] rounded-full bg-sky-200/25 blur-3xl" />
    <div class="site-container relative">
      <div class="mb-12 flex flex-col items-start justify-between gap-6 lg:flex-row lg:items-end">
        <div>
          <p class="eyebrow mb-4">
            <span class="grid size-5 place-items-center rounded-full bg-brand-100">
              <Sparkles :size="11" />
            </span>
            {{ t("compare.eyebrow") }}
          </p>
          <h2 class="section-title max-w-3xl">
            <span class="block">{{ t("compare.title1") }}</span>
            <span class="block">{{ t("compare.title2") }}</span>
          </h2>
        </div>
        <p class="section-copy max-w-md lg:text-right">
          {{ t("compare.description") }}
        </p>
      </div>

      <div class="overflow-hidden rounded-[28px] border border-white bg-white/75 p-2 shadow-lift backdrop-blur">
        <div class="hidden overflow-hidden rounded-[20px] border border-slate-200/80 md:block">
          <table class="w-full table-fixed border-collapse text-left">
            <thead>
              <tr class="border-b border-slate-200 bg-white">
                <th class="w-[17%] px-6 py-5 text-[11px] font-extrabold uppercase tracking-[0.14em] text-slate-400">{{ t("compare.dimension") }}</th>
                <th class="w-[26%] px-5 py-5">
                  <div class="flex items-center gap-2 text-sm font-bold text-slate-600">
                    <span class="grid size-8 place-items-center rounded-lg bg-slate-100 text-slate-400"><Cloud :size="16" /></span>
                    {{ t("compare.cloud") }}
                  </div>
                </th>
                <th class="w-[26%] px-5 py-5">
                  <div class="flex items-center gap-2 text-sm font-bold text-slate-600">
                    <span class="grid size-8 place-items-center rounded-lg bg-slate-100 text-slate-400"><ServerCog :size="16" /></span>
                    {{ t("compare.nas") }}
                  </div>
                </th>
                <th class="relative w-[31%] overflow-hidden bg-ink px-5 py-5 text-white">
                  <div class="pointer-events-none absolute inset-0 bg-[radial-gradient(circle_at_80%_0%,rgba(99,102,241,.35),transparent_50%)]" />
                  <div class="relative flex items-center gap-2 text-sm font-extrabold">
                    <span class="grid size-8 place-items-center rounded-lg bg-brand-600 text-white shadow-blue"><ShieldCheck :size="16" /></span>
                    LanPhotoNAS
                    <span class="ml-auto rounded-full bg-white/10 px-2 py-1 text-[8px] font-extrabold uppercase tracking-[0.12em] text-indigo-200">{{ t("compare.recommended") }}</span>
                  </div>
                </th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in rows" :key="row.label" class="border-b border-slate-100 last:border-0">
                <th class="bg-white px-6 py-6 text-sm font-extrabold text-ink">
                  <span class="mr-2 inline-grid size-6 place-items-center rounded-md bg-slate-100 text-[11px] text-slate-500">{{ row.icon }}</span>
                  {{ row.label }}
                </th>
                <td class="bg-white px-5 py-6 text-[13px] leading-6 text-slate-500">{{ row.cloud }}</td>
                <td class="bg-white px-5 py-6 text-[13px] leading-6 text-slate-500">{{ row.nas }}</td>
                <td class="relative bg-ink px-5 py-6 text-[13px] font-semibold leading-6 text-white">
                  <div class="pointer-events-none absolute inset-0 bg-[linear-gradient(135deg,rgba(79,70,229,.16),transparent_55%)]" />
                  <div class="relative flex items-start gap-2">
                    <span class="mt-0.5 grid size-4 shrink-0 place-items-center rounded-full bg-emerald-400/15 text-emerald-300">
                      <Check :size="10" :stroke-width="3.2" />
                    </span>
                    {{ row.lan }}
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>

        <div class="grid gap-3 md:hidden">
          <div class="rounded-2xl bg-ink px-4 py-4 text-white">
            <div class="flex items-center gap-2 text-sm font-extrabold">
              <span class="grid size-7 place-items-center rounded-lg bg-brand-600"><ShieldCheck :size="14" /></span>
              LanPhotoNAS
              <span class="ml-auto rounded-full bg-white/10 px-2 py-1 text-[8px] font-extrabold uppercase tracking-wider text-indigo-200">{{ t("compare.recommended") }}</span>
            </div>
          </div>
          <article v-for="row in rows" :key="row.label" class="rounded-2xl border border-slate-200 bg-white p-4">
            <div class="mb-3 flex items-center gap-2 text-xs font-extrabold text-ink">
              <span class="grid size-6 place-items-center rounded-md bg-slate-100 text-[10px] text-slate-500">{{ row.icon }}</span>
              {{ row.label }}
            </div>
            <div class="flex items-start gap-2 rounded-xl bg-indigo-50 px-3 py-3 text-[13px] font-semibold leading-5 text-brand-950">
              <Check :size="14" class="mt-0.5 shrink-0 text-brand-600" :stroke-width="3" />
              {{ row.lan }}
            </div>
            <div class="mt-3 grid grid-cols-2 gap-3 text-[11px] leading-5 text-slate-500">
              <p><span class="mb-1 block font-bold text-slate-400">{{ t("compare.cloudShort") }}</span>{{ row.cloud }}</p>
              <p><span class="mb-1 block font-bold text-slate-400">{{ t("compare.nasShort") }}</span>{{ row.nas }}</p>
            </div>
          </article>
        </div>
      </div>

      <div class="mt-6 flex flex-wrap items-center justify-center gap-x-8 gap-y-3 text-[11px] font-bold text-slate-500">
        <span class="flex items-center gap-1.5"><Check :size="13" class="text-emerald-600" />{{ t("compare.zeroHardware") }}</span>
        <span class="flex items-center gap-1.5"><Check :size="13" class="text-emerald-600" />{{ t("compare.fullSpeed") }}</span>
        <span class="flex items-center gap-1.5"><Check :size="13" class="text-emerald-600" />{{ t("compare.localPrivacy") }}</span>
        <span class="flex items-center gap-1.5"><Check :size="13" class="text-emerald-600" />{{ t("compare.lifetime") }}</span>
      </div>
    </div>
  </section>
</template>
