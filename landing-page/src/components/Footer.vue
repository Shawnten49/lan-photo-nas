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
            把照片留在家里，把掌控权留给自己。
          </p>
          <div class="mt-5 flex max-w-xl items-start gap-3 rounded-2xl border border-emerald-100 bg-emerald-50/70 px-4 py-3.5">
            <span class="mt-0.5 grid size-7 shrink-0 place-items-center rounded-lg bg-white text-emerald-600 shadow-sm">
              <ShieldCheck :size="15" />
            </span>
            <div>
              <p class="text-[11px] font-extrabold text-emerald-900">隐私承诺</p>
              <p class="mt-1 text-[11px] leading-5 text-emerald-800/70">100% 本地运行，不收集任何用户照片与隐私数据。</p>
            </div>
          </div>
        </div>

        <div class="flex flex-col gap-4 lg:items-end">
          <nav class="flex flex-wrap gap-x-5 gap-y-2 text-[11px] font-semibold text-slate-500" aria-label="页脚导航">
            <a href="#features" class="transition hover:text-ink">核心特性</a>
            <a href="#compare" class="transition hover:text-ink">对比优势</a>
            <a href="#download" class="transition hover:text-ink">下载试用</a>
            <a href="#pricing" class="transition hover:text-ink">价格方案</a>
            <a href="#faq" class="transition hover:text-ink">常见问题</a>
          </nav>
          <a
            :href="PERSONAL_HOME_URL"
            target="_blank"
            rel="noopener noreferrer"
            class="inline-flex items-center gap-1.5 text-[11px] font-bold text-slate-500 transition hover:text-brand-600"
          >
            访问个人主页
            <ArrowUpRight :size="13" />
          </a>
        </div>
      </div>

      <div class="mt-8 flex flex-col gap-3 border-t border-slate-200 pt-5 text-[10px] text-slate-400 sm:flex-row sm:items-center sm:justify-between">
        <p>© {{ year }} LanPhotoNAS. All rights reserved.</p>
        <p class="flex items-center gap-1.5">
          <Heart :size="11" class="text-rose-400" />
          Made for private memories · LOCAL ONLY
        </p>
      </div>
    </div>
  </footer>
</template>
