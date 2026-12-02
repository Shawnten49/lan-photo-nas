<script setup lang="ts">
import {
  Archive,
  ArrowRight,
  CalendarDays,
  Check,
  CloudOff,
  Copy,
  HardDrive,
  Laptop,
  Layers3,
  LockKeyhole,
  QrCode,
  ScanLine,
  ShieldCheck,
  Smartphone,
  Sparkles,
  Trash2,
  UploadCloud,
  Wifi,
} from "lucide-vue-next";
</script>

<template>
  <section id="features" class="relative overflow-hidden bg-white py-24 sm:py-28 lg:py-32">
    <div class="pointer-events-none absolute left-1/2 top-0 h-px w-2/3 -translate-x-1/2 bg-gradient-to-r from-transparent via-brand-200 to-transparent" />
    <div class="site-container">
      <div class="mb-12 grid items-end gap-6 lg:grid-cols-[1fr_0.72fr] lg:gap-16">
        <div>
          <p class="eyebrow mb-4">
            <span class="grid size-5 place-items-center rounded-full bg-brand-100">
              <Sparkles :size="11" />
            </span>
            {{ $t("features.eyebrow") }}
          </p>
          <h2 class="section-title max-w-3xl">
            <span class="block">{{ $t("features.title1") }}</span>
            <span class="block text-brand-600">{{ $t("features.title2") }}</span>
          </h2>
        </div>
        <p class="section-copy max-w-xl lg:justify-self-end">
          {{ $t("features.description") }}<strong class="font-bold text-ink">{{ $t("features.descriptionStrong") }}</strong>
        </p>
      </div>

      <div class="grid grid-cols-1 gap-4 md:grid-cols-2 lg:grid-cols-12">
        <article class="group relative min-h-[350px] overflow-hidden rounded-[26px] bg-[#0b1121] p-6 text-white shadow-lift sm:p-8 lg:col-span-7">
          <div class="pointer-events-none absolute inset-0 bg-[radial-gradient(circle_at_85%_10%,rgba(99,102,241,.3),transparent_35%)]" />
          <div class="pointer-events-none absolute inset-0 opacity-[0.06] [background-image:linear-gradient(rgba(255,255,255,.8)_1px,transparent_1px),linear-gradient(90deg,rgba(255,255,255,.8)_1px,transparent_1px)] [background-size:30px_30px]" />
          <div class="relative flex h-full flex-col">
            <div class="flex items-center justify-between">
              <span class="grid size-11 place-items-center rounded-2xl border border-white/10 bg-white/10 text-indigo-200 backdrop-blur">
                <Layers3 :size="21" />
              </span>
              <span class="rounded-full border border-emerald-400/20 bg-emerald-400/10 px-3 py-1.5 text-[10px] font-extrabold uppercase tracking-[0.14em] text-emerald-300">
                {{ $t("features.atomicBadge") }}
              </span>
            </div>
            <h3 class="mt-7 text-2xl font-extrabold tracking-[-0.035em]">{{ $t("features.atomicTitle") }}</h3>
            <p class="mt-3 max-w-lg text-sm leading-6 text-slate-400">
              {{ $t("features.atomicBody") }}
            </p>

            <div class="mt-auto pt-8">
              <div class="rounded-2xl border border-white/10 bg-white/[0.055] p-3 backdrop-blur-sm">
                <div class="grid grid-cols-[1fr_20px_1fr_20px_1fr_20px_1fr] items-center gap-1">
                  <div class="rounded-xl bg-white px-2 py-2.5 text-center text-ink">
                    <Copy :size="13" class="mx-auto mb-1.5 text-brand-600" />
                    <p class="text-[9px] font-extrabold">{{ $t("features.copy") }}</p>
                  </div>
                  <ArrowRight :size="11" class="mx-auto text-indigo-300" />
                  <div class="rounded-xl bg-white px-2 py-2.5 text-center text-ink">
                    <ShieldCheck :size="13" class="mx-auto mb-1.5 text-brand-600" />
                    <p class="text-[9px] font-extrabold">{{ $t("features.verify") }}</p>
                  </div>
                  <ArrowRight :size="11" class="mx-auto text-indigo-300" />
                  <div class="rounded-xl bg-white px-2 py-2.5 text-center text-ink">
                    <HardDrive :size="13" class="mx-auto mb-1.5 text-brand-600" />
                    <p class="text-[9px] font-extrabold">{{ $t("features.switch") }}</p>
                  </div>
                  <ArrowRight :size="11" class="mx-auto text-indigo-300" />
                  <div class="rounded-xl border border-white/10 bg-white/10 px-2 py-2.5 text-center">
                    <Trash2 :size="13" class="mx-auto mb-1.5 text-indigo-200" />
                    <p class="text-[9px] font-extrabold text-white">{{ $t("features.cleanup") }}</p>
                  </div>
                </div>
                <div class="mt-2 flex items-center justify-between gap-3 rounded-lg bg-black/20 px-2.5 py-1.5">
                  <span class="font-mono text-[8px] text-slate-500">sha256 96c7...a31f</span>
                  <span class="flex items-center gap-1 text-[8px] font-bold text-emerald-300">
                    <Check :size="9" :stroke-width="3" />
                    HASH MATCH
                  </span>
                </div>
              </div>
            </div>
          </div>
        </article>

        <article class="group relative min-h-[350px] overflow-hidden rounded-[26px] border border-slate-200/80 bg-gradient-to-b from-[#f2f4ff] to-[#fafbff] p-6 shadow-card sm:p-8 lg:col-span-5">
          <div class="pointer-events-none absolute -right-16 -top-16 size-56 rounded-full border-[28px] border-white/70" />
          <div class="relative">
            <span class="grid size-11 place-items-center rounded-2xl bg-brand-600 text-white shadow-blue">
              <CloudOff :size="21" />
            </span>
            <h3 class="mt-7 max-w-sm text-2xl font-extrabold tracking-[-0.035em] text-ink">{{ $t("features.offlineTitle1") }}<br />{{ $t("features.offlineTitle2") }}</h3>
            <p class="mt-3 max-w-sm text-sm leading-6 text-slate-600">
              {{ $t("features.offlineBody") }}
            </p>
          </div>

          <div class="relative mx-auto mt-8 h-[126px] max-w-[280px]">
            <div class="absolute left-0 top-6 w-[68%] -rotate-6 rounded-2xl border border-white bg-white/85 p-2 shadow-card backdrop-blur">
              <div class="aspect-[2.2/1] rounded-xl bg-gradient-to-br from-[#86a998] via-[#44705f] to-[#1c3934]" />
            </div>
            <div class="absolute right-0 top-0 w-[68%] rotate-6 rounded-2xl border border-white bg-white/90 p-2 shadow-card backdrop-blur">
              <div class="aspect-[2.2/1] rounded-xl bg-gradient-to-br from-[#edbb88] via-[#bf7362] to-[#3b5268]" />
            </div>
            <div class="absolute bottom-0 left-1/2 z-10 flex -translate-x-1/2 items-center gap-1.5 rounded-full border border-emerald-100 bg-white px-3 py-1.5 text-[9px] font-extrabold text-emerald-700 shadow-sm">
              <span class="size-1.5 rounded-full bg-emerald-500" />
              {{ $t("features.diskOfflineBadge") }}
            </div>
          </div>
        </article>

        <article class="group overflow-hidden rounded-[24px] border border-slate-200/80 bg-white p-6 shadow-card transition hover:-translate-y-1 hover:border-brand-200 lg:col-span-4">
          <div class="flex items-center justify-between">
            <span class="grid size-10 place-items-center rounded-xl bg-indigo-50 text-brand-600">
              <CalendarDays :size="19" />
            </span>
            <span class="text-[9px] font-extrabold uppercase tracking-[0.15em] text-slate-400">{{ $t("features.eventBadge") }}</span>
          </div>
          <h3 class="mt-6 text-lg font-extrabold tracking-[-0.025em] text-ink">{{ $t("features.eventTitle") }}</h3>
          <p class="mt-2 text-sm leading-6 text-slate-500">{{ $t("features.eventBody") }}</p>

          <div class="relative mt-6 space-y-2">
            <div class="flex items-center gap-3 rounded-xl border border-brand-100 bg-brand-50/80 px-3 py-2.5">
              <span class="grid size-8 shrink-0 place-items-center rounded-lg bg-brand-600 text-white">
                <Archive :size="14" />
              </span>
              <div class="min-w-0">
                <p class="truncate text-[11px] font-extrabold text-ink">{{ $t("features.eventFolder") }}</p>
                <p class="text-[9px] text-slate-400">{{ $t("features.eventMeta") }}</p>
              </div>
            </div>
            <div class="flex items-center gap-3 rounded-xl border border-slate-100 px-3 py-2.5">
              <span class="grid size-8 shrink-0 place-items-center rounded-lg bg-slate-100 text-slate-400">
                <CalendarDays :size="14" />
              </span>
              <div class="min-w-0">
                <p class="truncate text-[11px] font-bold text-slate-600">{{ $t("features.monthFolder") }}</p>
                <p class="text-[9px] text-slate-400">{{ $t("features.monthMeta") }}</p>
              </div>
            </div>
          </div>
        </article>

        <article class="group overflow-hidden rounded-[24px] border border-slate-200/80 bg-white p-6 shadow-card transition hover:-translate-y-1 hover:border-brand-200 lg:col-span-4">
          <div class="flex items-center justify-between">
            <span class="grid size-10 place-items-center rounded-xl bg-indigo-50 text-brand-600">
              <UploadCloud :size="19" />
            </span>
            <span class="flex items-center gap-1 rounded-full bg-emerald-50 px-2 py-1 text-[9px] font-bold text-emerald-700">
              <Wifi :size="9" />
              {{ $t("features.threads") }}
            </span>
          </div>
          <h3 class="mt-6 text-lg font-extrabold tracking-[-0.025em] text-ink">{{ $t("features.uploadTitle") }}</h3>
          <p class="mt-2 text-sm leading-6 text-slate-500">{{ $t("features.uploadBody") }}</p>

          <div class="mt-6 rounded-2xl bg-slate-50 p-3">
            <div class="mb-3 flex items-center justify-between">
              <span class="text-[10px] font-bold text-slate-600">IMG_4821.MOV</span>
              <span class="text-[10px] font-extrabold text-brand-600">84%</span>
            </div>
            <div class="flex gap-1">
              <span v-for="index in 16" :key="index" class="h-2 flex-1 rounded-full" :class="index < 14 ? 'bg-brand-500' : 'bg-slate-200'" />
            </div>
            <div class="mt-3 flex items-center justify-between text-[9px] font-semibold text-slate-400">
              <span>3.2 GB / 3.8 GB</span>
              <span>{{ $t("features.dedupe") }}</span>
            </div>
          </div>
        </article>

        <article class="group overflow-hidden rounded-[24px] border border-slate-200/80 bg-[#f8f9fd] p-6 shadow-card transition hover:-translate-y-1 hover:border-brand-200 lg:col-span-4">
          <div class="flex items-center justify-between">
            <span class="grid size-10 place-items-center rounded-xl bg-white text-brand-600 shadow-sm">
              <Smartphone :size="19" />
            </span>
            <span class="flex items-center gap-1 text-[9px] font-bold text-slate-400">
              <LockKeyhole :size="9" />
              {{ $t("features.permission") }}
            </span>
          </div>
          <h3 class="mt-6 text-lg font-extrabold tracking-[-0.025em] text-ink">{{ $t("features.releaseTitle") }}</h3>
          <p class="mt-2 text-sm leading-6 text-slate-500">{{ $t("features.releaseBody") }}</p>

          <div class="mt-6 flex items-center gap-5 rounded-2xl border border-white bg-white/80 p-4 shadow-sm">
            <div class="relative grid size-[76px] shrink-0 place-items-center rounded-full" style="background: conic-gradient(#4f46e5 0 73%, #e8eaf2 73% 100%)">
              <div class="grid size-[58px] place-items-center rounded-full bg-white text-center">
                <div>
                  <p class="text-lg font-extrabold leading-none tracking-[-0.05em] text-ink">73%</p>
                  <p class="mt-1 text-[7px] font-bold text-slate-400">{{ $t("features.safeRelease") }}</p>
                </div>
              </div>
            </div>
            <div class="min-w-0 flex-1 space-y-2">
              <div class="flex justify-between text-[9px] font-semibold">
                <span class="text-slate-500">{{ $t("features.backedUp") }}</span>
                <span class="font-extrabold text-brand-600">{{ $t("features.itemsCount") }}</span>
              </div>
              <div class="h-1.5 overflow-hidden rounded-full bg-slate-100">
                <div class="h-full w-[73%] rounded-full bg-brand-500" />
              </div>
              <div class="flex justify-between text-[8px] text-slate-400">
                <span>{{ $t("features.expectedRelease") }}</span>
                <span>{{ $t("features.confirmable") }}</span>
              </div>
            </div>
          </div>
        </article>

        <article class="relative overflow-hidden rounded-[26px] border border-slate-200/80 bg-gradient-to-r from-white via-white to-indigo-50/70 p-6 shadow-card sm:p-8 lg:col-span-12">
          <div class="grid items-center gap-8 lg:grid-cols-[1fr_0.86fr]">
            <div class="max-w-xl">
              <div class="flex items-center gap-3">
                <span class="grid size-10 place-items-center rounded-xl bg-brand-600 text-white shadow-blue">
                  <ScanLine :size="19" />
                </span>
                <span class="text-[10px] font-extrabold uppercase tracking-[0.16em] text-brand-600">{{ $t("features.connectionBadge") }}</span>
              </div>
              <h3 class="mt-5 text-xl font-extrabold tracking-[-0.03em] text-ink sm:text-2xl">{{ $t("features.connectionTitle") }}</h3>
              <p class="mt-2 max-w-lg text-sm leading-6 text-slate-500">
                {{ $t("features.connectionBody") }}
              </p>
              <div class="mt-5 flex flex-wrap gap-2">
                <span class="rounded-full border border-slate-200 bg-white px-3 py-1.5 text-[10px] font-bold text-slate-600">{{ $t("features.mdns") }}</span>
                <span class="rounded-full border border-slate-200 bg-white px-3 py-1.5 text-[10px] font-bold text-slate-600">{{ $t("features.probe") }}</span>
                <span class="rounded-full border border-slate-200 bg-white px-3 py-1.5 text-[10px] font-bold text-slate-600">{{ $t("features.qrFallback") }}</span>
              </div>
            </div>

            <div class="relative mx-auto flex h-[190px] w-full max-w-[440px] items-center justify-center overflow-hidden rounded-2xl border border-white bg-white/70 px-5">
              <div class="absolute inset-0 opacity-50 [background-image:radial-gradient(#94a3b8_1px,transparent_1px)] [background-size:18px_18px] [mask-image:radial-gradient(ellipse,black,transparent_72%)]" />
              <div class="relative flex w-full items-center justify-between">
                <div class="grid size-16 place-items-center rounded-2xl border border-slate-200 bg-white shadow-card">
                  <Laptop :size="25" class="text-slate-700" />
                </div>
                <div class="relative flex flex-1 items-center px-3">
                  <div class="h-px w-full bg-gradient-to-r from-slate-300 via-brand-400 to-slate-300" />
                  <span class="absolute left-1/2 top-1/2 grid size-10 -translate-x-1/2 -translate-y-1/2 place-items-center rounded-full border border-brand-100 bg-white text-brand-600 shadow-blue">
                    <Wifi :size="17" />
                    <span class="absolute inset-0 -m-2 rounded-full border border-brand-200/50 motion-safe:animate-ping" />
                  </span>
                </div>
                <div class="grid size-16 place-items-center rounded-2xl border border-slate-200 bg-white shadow-card">
                  <Smartphone :size="25" class="text-slate-700" />
                </div>
                <div class="ml-4 rounded-2xl border border-slate-200 bg-white p-2 shadow-card">
                  <QrCode :size="48" :stroke-width="1.4" class="text-ink" />
                </div>
              </div>
              <div class="absolute bottom-3 left-1/2 flex -translate-x-1/2 items-center gap-1.5 rounded-full bg-ink px-3 py-1.5 text-[9px] font-bold text-white">
                <span class="size-1.5 rounded-full bg-emerald-400" />
                {{ $t("features.found") }}
              </div>
            </div>
          </div>
        </article>
      </div>
    </div>
  </section>
</template>
