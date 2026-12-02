<script setup lang="ts">
import { Heart, Images, LayoutGrid, Search, Settings2, Sparkles } from "lucide-vue-next";

withDefaults(
  defineProps<{
    laptopImage?: string;
    phoneImage?: string;
  }>(),
  {
    laptopImage: "",
    phoneImage: "",
  },
);

const photos = [
  "from-[#f9c97c] via-[#ec8f6a] to-[#445a70]",
  "from-[#8caa92] via-[#456f61] to-[#172d2b]",
  "from-[#b9c6df] via-[#7e91b5] to-[#43546e]",
  "from-[#f3a784] via-[#bd685e] to-[#4b3343]",
  "from-[#c1d6e8] via-[#7899b2] to-[#446a78]",
  "from-[#d9bd8b] via-[#a47a55] to-[#4e4636]",
];
</script>

<template>
  <div class="relative mx-auto w-full max-w-[690px] pb-12 sm:pb-16">
    <div class="relative overflow-hidden rounded-[18px] border border-slate-300/70 bg-[#11172b] p-[5px] shadow-[0_35px_80px_-32px_rgba(15,23,42,.6)]">
      <div class="relative aspect-[16/10] overflow-hidden rounded-[13px] bg-cloud">
        <img v-if="laptopImage" :src="laptopImage" :alt="$t('shell.laptopAlt')" class="size-full object-cover" />
        <template v-else>
          <div class="flex h-7 items-center gap-2 border-b border-slate-200 bg-white px-3">
            <div class="flex gap-1">
              <span class="size-1.5 rounded-full bg-[#ff6b6b]" />
              <span class="size-1.5 rounded-full bg-[#ffd93d]" />
              <span class="size-1.5 rounded-full bg-[#6bcb77]" />
            </div>
            <div class="mx-auto flex h-4 w-[44%] items-center justify-center rounded-md bg-slate-100 text-[5px] font-semibold text-slate-400">
              lanphotonas.local
            </div>
          </div>

          <div class="flex h-[calc(100%-1.75rem)]">
            <aside class="flex w-[17%] flex-col bg-[#0b1121] p-2.5 text-white">
              <div class="mb-4 flex items-center gap-1.5">
                <span class="grid size-4 place-items-center rounded-md bg-brand-500 text-[7px] font-black">L</span>
                <span class="text-[6px] font-extrabold tracking-tight">LanPhotoNAS</span>
              </div>
              <div class="mb-2 flex items-center gap-1.5 rounded-md bg-white/10 px-1.5 py-1.5 text-[6px] font-bold text-white">
                <LayoutGrid :size="7" />
                {{ $t("shell.timeline") }}
              </div>
              <div class="flex items-center gap-1.5 px-1.5 py-1.5 text-[6px] text-slate-400">
                <Images :size="7" />
                {{ $t("shell.events") }}
              </div>
              <div class="flex items-center gap-1.5 px-1.5 py-1.5 text-[6px] text-slate-400">
                <Heart :size="7" />
                {{ $t("shell.favorites") }}
              </div>
              <div class="mt-auto flex items-center gap-1.5 rounded-md bg-white/[0.06] p-1.5">
                <span class="grid size-4 place-items-center rounded-full bg-gradient-to-br from-orange-200 to-indigo-300 text-[5px] font-black text-white">S</span>
                <div class="min-w-0">
                  <p class="truncate text-[5px] font-bold text-white">Shawn</p>
                  <p class="text-[4px] text-slate-500">{{ $t("shell.admin") }}</p>
                </div>
              </div>
            </aside>

            <div class="min-w-0 flex-1 bg-[#f7f8fc] p-3.5">
              <div class="mb-3 flex items-end justify-between">
                <div>
                  <p class="text-[5px] font-bold uppercase tracking-[0.16em] text-brand-600">Your memories</p>
                  <p class="mt-0.5 text-[11px] font-extrabold tracking-[-0.04em] text-ink">{{ $t("shell.album") }}</p>
                  <p class="mt-0.5 text-[5px] text-slate-400">{{ $t("shell.albumMeta") }}</p>
                </div>
                <div class="flex items-center gap-1.5">
                  <div class="grid size-5 place-items-center rounded-md border border-slate-200 bg-white text-slate-400">
                    <Search :size="7" />
                  </div>
                  <div class="flex h-5 items-center gap-1 rounded-md bg-brand-600 px-2 text-[5px] font-bold text-white">
                    <Sparkles :size="6" />
                    {{ $t("shell.autoArchive") }}
                  </div>
                </div>
              </div>

              <div class="mb-2 flex items-center justify-between">
                <span class="text-[6px] font-extrabold text-slate-800">{{ $t("shell.trip") }}</span>
                <span class="rounded-full bg-indigo-50 px-1.5 py-0.5 text-[4px] font-bold text-brand-600">{{ $t("shell.items") }}</span>
              </div>

              <div class="grid grid-cols-3 gap-1.5">
                <div
                  v-for="(gradient, index) in photos"
                  :key="gradient"
                  class="relative overflow-hidden rounded-md bg-gradient-to-br"
                  :class="[gradient, index === 0 ? 'col-span-2 aspect-[2/1.05]' : 'aspect-square']"
                >
                  <div class="absolute -bottom-1/3 -right-1/4 size-3/4 rounded-full bg-white/20 blur-sm" />
                  <div v-if="index === 0" class="absolute inset-x-0 bottom-0 bg-gradient-to-t from-black/45 to-transparent p-1.5 pt-4">
                    <p class="text-[5px] font-bold text-white">{{ $t("shell.golden") }}</p>
                    <p class="text-[3.5px] text-white/65">2026.11.20 · 16:42</p>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </template>
      </div>
    </div>

    <div class="mx-auto h-3 w-[92%] rounded-b-[50%] border-x border-b border-slate-300/80 bg-gradient-to-b from-slate-200 to-slate-100 shadow-sm" />
    <div class="mx-auto h-1 w-[18%] rounded-b-lg bg-slate-300/70" />

    <div class="absolute -bottom-1 right-0 z-20 w-[24%] min-w-[96px] max-w-[142px] rounded-[22px] border-[3px] border-[#141a2b] bg-[#141a2b] p-[2px] shadow-[0_24px_45px_-18px_rgba(15,23,42,.7)] sm:-right-2">
      <div class="relative aspect-[9/18] overflow-hidden rounded-[16px] bg-[#f6f7fb]">
        <img v-if="phoneImage" :src="phoneImage" :alt="$t('shell.phoneAlt')" class="size-full object-cover" />
        <template v-else>
          <div class="absolute left-1/2 top-1.5 z-10 h-1.5 w-[38%] -translate-x-1/2 rounded-full bg-[#101525]" />
          <div class="px-2 pb-2 pt-4">
            <div class="mb-2 flex items-center justify-between">
              <div>
                <p class="text-[4px] font-bold uppercase tracking-[0.13em] text-brand-600">My memories</p>
                <p class="text-[7px] font-extrabold tracking-[-0.04em] text-ink">{{ $t("shell.album") }}</p>
              </div>
              <div class="grid size-4 place-items-center rounded-full bg-white shadow-sm">
                <Settings2 :size="5" class="text-slate-400" />
              </div>
            </div>
            <div class="relative mb-1.5 aspect-[1/1.1] overflow-hidden rounded-lg bg-gradient-to-br from-[#f7c893] via-[#d4876d] to-[#41596c]">
              <div class="absolute -right-3 top-2 size-10 rounded-full bg-white/25 blur-sm" />
              <div class="absolute inset-x-0 bottom-0 bg-gradient-to-t from-black/50 to-transparent p-1.5 pt-5">
                <p class="text-[4px] font-bold text-white">{{ $t("shell.sunset") }}</p>
                <p class="mt-0.5 text-[3px] text-white/60">{{ $t("shell.memories") }}</p>
              </div>
            </div>
            <div class="grid grid-cols-2 gap-1">
              <div class="aspect-square rounded-md bg-gradient-to-br from-[#9bb7a1] to-[#2e5d52]" />
              <div class="aspect-square rounded-md bg-gradient-to-br from-[#bdc9dd] to-[#586c8a]" />
            </div>
            <div class="mt-1.5 flex items-center justify-around rounded-full bg-white py-1 shadow-sm">
              <LayoutGrid :size="5" class="text-brand-600" />
              <Images :size="5" class="text-slate-300" />
              <Heart :size="5" class="text-slate-300" />
            </div>
          </div>
        </template>
      </div>
    </div>

    <p class="mt-3 text-center text-[9px] font-semibold uppercase tracking-[0.14em] text-slate-400">
      {{ $t("shell.disclaimer") }}
    </p>
  </div>
</template>
