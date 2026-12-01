<script setup lang="ts">
import { ArrowUpRight, Menu, X } from "lucide-vue-next";
import { ref } from "vue";
import LogoMark from "./LogoMark.vue";

const menuOpen = ref(false);

const navItems = [
  { label: "核心特性", href: "#features" },
  { label: "对比优势", href: "#compare" },
  { label: "下载试用", href: "#download" },
  { label: "价格方案", href: "#pricing" },
  { label: "常见问题", href: "#faq" },
];
</script>

<template>
  <header class="sticky top-0 z-50 border-b border-slate-200/70 bg-white/80 backdrop-blur-xl">
    <div class="site-container flex h-[74px] items-center justify-between">
      <a href="#top" class="rounded-xl focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-brand-600">
        <LogoMark />
      </a>

      <nav class="hidden items-center gap-1 lg:flex" aria-label="主导航">
        <a
          v-for="item in navItems"
          :key="item.href"
          :href="item.href"
          class="rounded-lg px-3.5 py-2 text-[13px] font-semibold text-slate-600 transition hover:bg-slate-100 hover:text-ink focus-visible:outline focus-visible:outline-2 focus-visible:outline-brand-600"
        >
          {{ item.label }}
        </a>
      </nav>

      <div class="hidden items-center gap-2 md:flex">
        <a
          href="#download"
          class="rounded-xl px-4 py-2.5 text-[13px] font-bold text-slate-700 transition hover:bg-slate-100 hover:text-ink focus-visible:outline focus-visible:outline-2 focus-visible:outline-brand-600"
        >
          免费下载
        </a>
        <a
          href="#pricing"
          class="inline-flex items-center gap-1.5 rounded-xl bg-ink px-4 py-2.5 text-[13px] font-bold text-white shadow-sm transition hover:-translate-y-0.5 hover:bg-brand-700 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
        >
          获取专业版
          <ArrowUpRight :size="14" :stroke-width="2.2" />
        </a>
      </div>

      <button
        type="button"
        class="grid size-10 place-items-center rounded-xl border border-slate-200 bg-white text-slate-700 md:hidden"
        :aria-label="menuOpen ? '关闭导航菜单' : '打开导航菜单'"
        :aria-expanded="menuOpen"
        @click="menuOpen = !menuOpen"
      >
        <X v-if="menuOpen" :size="20" />
        <Menu v-else :size="20" />
      </button>
    </div>

    <Transition
      enter-active-class="transition duration-200 ease-out"
      enter-from-class="-translate-y-2 opacity-0"
      enter-to-class="translate-y-0 opacity-100"
      leave-active-class="transition duration-150 ease-in"
      leave-from-class="translate-y-0 opacity-100"
      leave-to-class="-translate-y-2 opacity-0"
    >
      <div v-if="menuOpen" class="absolute inset-x-0 top-full border-t border-slate-200 bg-white/95 px-5 py-4 shadow-card backdrop-blur-xl md:hidden">
        <nav class="mx-auto flex max-w-7xl flex-col gap-1" aria-label="移动端导航">
          <a
            v-for="item in navItems"
            :key="item.href"
            :href="item.href"
            class="rounded-xl px-3 py-3 text-sm font-semibold text-slate-700 hover:bg-slate-50"
            @click="menuOpen = false"
          >
            {{ item.label }}
          </a>
          <div class="mt-2 grid grid-cols-2 gap-2">
            <a href="#download" class="button-secondary !py-3" @click="menuOpen = false">免费下载</a>
            <a href="#pricing" class="button-primary !py-3" @click="menuOpen = false">获取专业版</a>
          </div>
        </nav>
      </div>
    </Transition>
  </header>
</template>
