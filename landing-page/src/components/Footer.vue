<script setup lang="ts">
import { ArrowUpRight, Heart, ShieldCheck } from "lucide-vue-next";
import { PERSONAL_HOME_URL } from "../config/links";
import LogoMark from "./LogoMark.vue";

const year = new Date().getFullYear();
</script>

<template>
  <footer class="border-t border-slate-200 bg-[#f7f8fc]">
    <div class="site-container py-10 sm:py-12">
      <div class="grid gap-8 lg:grid-cols-[1fr_auto] lg:items-end">
        <div>
          <LogoMark />
          <p class="mt-4 max-w-xl text-sm leading-7 text-slate-500">
            {{ $t("footer.tagline") }}
          </p>
          <div class="mt-5 flex max-w-xl items-start gap-3 rounded-2xl border border-emerald-100 bg-emerald-50/70 px-4 py-3.5">
            <span class="mt-0.5 grid size-7 shrink-0 place-items-center rounded-lg bg-white text-emerald-600 shadow-sm">
              <ShieldCheck :size="15" />
            </span>
            <div>
              <p class="text-[11px] font-extrabold text-emerald-900">{{ $t("footer.privacyTitle") }}</p>
              <p class="mt-1 text-[11px] leading-5 text-emerald-800/70">{{ $t("footer.privacyBody") }}</p>
            </div>
          </div>
        </div>

        <div class="flex flex-col gap-4 lg:items-end">
          <nav class="flex flex-wrap gap-x-5 gap-y-2 text-[11px] font-semibold text-slate-500" :aria-label="$t('footer.footerNav')">
            <a href="#features" class="transition hover:text-ink">{{ $t("nav.features") }}</a>
            <a href="#compare" class="transition hover:text-ink">{{ $t("nav.compare") }}</a>
            <a href="#download" class="transition hover:text-ink">{{ $t("nav.download") }}</a>
            <a href="#pricing" class="transition hover:text-ink">{{ $t("nav.pricing") }}</a>
            <a href="#faq" class="transition hover:text-ink">{{ $t("nav.faq") }}</a>
          </nav>
          <a
            :href="PERSONAL_HOME_URL"
            target="_blank"
            rel="noopener noreferrer"
            class="inline-flex items-center gap-1.5 text-[11px] font-bold text-slate-500 transition hover:text-brand-600"
          >
            {{ $t("footer.personalHome") }}
            <ArrowUpRight :size="13" />
          </a>
        </div>
      </div>

      <div class="mt-8 flex flex-col gap-3 border-t border-slate-200 pt-5 text-[10px] text-slate-400 sm:flex-row sm:items-center sm:justify-between">
        <p>© {{ year }} LanPhotoNAS. All rights reserved.</p>
        <p class="flex items-center gap-1.5">
          <Heart :size="11" class="text-rose-400" />
          {{ $t("footer.madeFor") }}
        </p>
      </div>
    </div>
  </footer>
</template>
