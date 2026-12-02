<script setup lang="ts">
import { ArrowUpRight, Menu, X } from "lucide-vue-next";
import { computed, ref } from "vue";
import { useI18n } from "vue-i18n";
import LogoMark from "./LogoMark.vue";
import SiteLanguageSwitch from "./SiteLanguageSwitch.vue";

const menuOpen = ref(false);
const { t } = useI18n();

const navItems = computed(() => [
  { label: t("nav.features"), href: "#features" },
  { label: t("nav.compare"), href: "#compare" },
  { label: t("nav.download"), href: "#download" },
  { label: t("nav.pricing"), href: "#pricing" },
  { label: t("nav.faq"), href: "#faq" },
]);
</script>

<template>
  <header class="sticky top-0 z-50 border-b border-slate-200/70 bg-white/80 backdrop-blur-xl">
    <div class="site-container flex h-[74px] items-center justify-between">
      <a href="#top" class="rounded-xl focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-brand-600">
        <LogoMark />
      </a>

      <nav class="hidden items-center gap-1 lg:flex" :aria-label="t('nav.mainAria')">
        <a
          v-for="item in navItems"
          :key="item.href"
          :href="item.href"
          class="rounded-lg px-3.5 py-2 text-[13px] font-semibold text-slate-600 transition hover:bg-slate-100 hover:text-ink focus-visible:outline focus-visible:outline-2 focus-visible:outline-brand-600"
        >
          {{ item.label }}
        </a>
      </nav>

      <div class="flex shrink-0 items-center gap-2">
        <div class="hidden items-center gap-2 md:flex">
          <a
            href="#download"
            class="rounded-xl px-4 py-2.5 text-[13px] font-bold text-slate-700 transition hover:bg-slate-100 hover:text-ink focus-visible:outline focus-visible:outline-2 focus-visible:outline-brand-600"
          >
            {{ t("nav.freeDownload") }}
          </a>
          <a
            href="#pricing"
            class="inline-flex items-center gap-1.5 rounded-xl bg-ink px-4 py-2.5 text-[13px] font-bold text-white shadow-sm transition hover:-translate-y-0.5 hover:bg-brand-700 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
          >
            {{ t("nav.getPro") }}
            <ArrowUpRight :size="14" :stroke-width="2.2" />
          </a>
        </div>
        <button
          type="button"
          class="grid size-10 place-items-center rounded-xl border border-slate-200 bg-white text-slate-700 md:hidden"
          :aria-label="menuOpen ? t('nav.closeMenu') : t('nav.openMenu')"
          :aria-expanded="menuOpen"
          @click="menuOpen = !menuOpen"
        >
          <X v-if="menuOpen" :size="20" />
          <Menu v-else :size="20" />
        </button>
        <SiteLanguageSwitch compact />
      </div>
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
        <nav class="mx-auto flex max-w-7xl flex-col gap-1" :aria-label="t('nav.mobileAria')">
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
            <a href="#download" class="button-secondary !py-3" @click="menuOpen = false">{{ t("nav.freeDownload") }}</a>
            <a href="#pricing" class="button-primary !py-3" @click="menuOpen = false">{{ t("nav.getPro") }}</a>
          </div>
        </nav>
      </div>
    </Transition>
  </header>
</template>
