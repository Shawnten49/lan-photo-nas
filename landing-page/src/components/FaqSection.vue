<script setup lang="ts">
import { ChevronDown, CircleHelp, Download, Mail, MessageCircle, ShieldCheck, Sparkles } from "lucide-vue-next";
import { ref } from "vue";
import { computed } from "vue";
import { useI18n } from "vue-i18n";
import { SUPPORT_CONTACT } from "../config/links";

const openIndex = ref<number | null>(0);
const { t } = useI18n();

const faqs = computed(() => [
  {
    question: t("faq.q1"),
    answer: t("faq.a1"),
  },
  {
    question: t("faq.q2"),
    answer: t("faq.a2"),
  },
  {
    question: t("faq.q3"),
    answer: t("faq.a3"),
  },
  {
    question: t("faq.q4"),
    answer: t("faq.a4"),
  },
  {
    question: t("faq.q5"),
    answer: t("faq.a5"),
    highlight: true,
  },
  {
    question: t("faq.q6"),
    answer: t("faq.a6"),
    support: true,
  },
]);

function toggle(index: number) {
  openIndex.value = openIndex.value === index ? null : index;
}
</script>

<template>
  <section id="faq" class="relative overflow-hidden bg-white py-24 sm:py-28 lg:py-32">
    <div class="pointer-events-none absolute -left-44 top-20 size-[420px] rounded-full bg-indigo-100/50 blur-3xl" />
    <div class="site-container relative grid gap-10 lg:grid-cols-[0.7fr_1.3fr] lg:gap-20">
      <div class="lg:sticky lg:top-28 lg:self-start">
        <p class="eyebrow mb-4">
          <span class="grid size-5 place-items-center rounded-full bg-brand-100"><CircleHelp :size="11" /></span>
          {{ t("faq.eyebrow") }}
        </p>
        <h2 class="section-title">
          <span class="block">{{ t("faq.title1") }}</span>
          <span class="block">{{ t("faq.title2") }}</span>
        </h2>
        <p class="section-copy mt-5 max-w-md">{{ t("faq.description") }}</p>

        <div class="mt-8 rounded-2xl border border-slate-200 bg-slate-50/80 p-4">
          <div class="flex items-start gap-3">
            <span class="grid size-9 shrink-0 place-items-center rounded-xl bg-white text-brand-600 shadow-sm">
              <ShieldCheck :size="17" />
            </span>
            <div>
              <p class="text-[11px] font-extrabold text-ink">{{ t("faq.tryTitle") }}</p>
              <p class="mt-1 text-[10px] leading-5 text-slate-500">{{ t("faq.tryBody") }}</p>
            </div>
          </div>
          <a href="#download" class="mt-4 flex items-center justify-center gap-2 rounded-xl bg-white px-4 py-3 text-[11px] font-extrabold text-brand-700 shadow-sm ring-1 ring-slate-200 transition hover:ring-brand-200">
            <Download :size="13" />
            {{ t("faq.getFree") }}
          </a>
        </div>
      </div>

      <div class="space-y-3">
        <article
          v-for="(faq, index) in faqs"
          :key="faq.question"
          class="overflow-hidden rounded-2xl border transition duration-200"
          :class="openIndex === index ? 'border-brand-200 bg-white shadow-card' : 'border-slate-200 bg-white hover:border-slate-300'"
        >
          <button
            type="button"
            class="flex w-full items-center justify-between gap-5 px-5 py-5 text-left focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-[-2px] focus-visible:outline-brand-600 sm:px-6"
            :aria-expanded="openIndex === index"
            :aria-controls="`faq-panel-${index}`"
            @click="toggle(index)"
          >
            <span class="flex items-start gap-3.5">
              <span
                class="mt-0.5 grid size-6 shrink-0 place-items-center rounded-lg text-[9px] font-extrabold"
                :class="openIndex === index ? 'bg-brand-600 text-white' : 'bg-slate-100 text-slate-400'"
              >
                {{ String(index + 1).padStart(2, "0") }}
              </span>
              <span class="text-sm font-extrabold leading-6 text-ink sm:text-[15px]">{{ faq.question }}</span>
            </span>
            <span
              class="grid size-7 shrink-0 place-items-center rounded-full transition duration-200"
              :class="openIndex === index ? 'rotate-180 bg-brand-50 text-brand-600' : 'bg-slate-100 text-slate-400'"
            >
              <ChevronDown :size="14" />
            </span>
          </button>

          <Transition
            enter-active-class="transition duration-200 ease-out"
            enter-from-class="-translate-y-1 opacity-0"
            enter-to-class="translate-y-0 opacity-100"
            leave-active-class="transition duration-150 ease-in"
            leave-from-class="translate-y-0 opacity-100"
            leave-to-class="-translate-y-1 opacity-0"
          >
            <div v-if="openIndex === index" :id="`faq-panel-${index}`" class="px-5 pb-5 sm:px-6 sm:pb-6">
              <div class="ml-[38px] border-t border-slate-100 pt-4">
                <p class="text-[13px] leading-7 text-slate-500">{{ faq.answer }}</p>

                <div v-if="faq.highlight" class="mt-4 flex items-start gap-2.5 rounded-xl border border-amber-100 bg-amber-50 px-3.5 py-3 text-[10px] leading-5 text-amber-900/75">
                  <Sparkles :size="13" class="mt-0.5 shrink-0 text-amber-600" />
                  {{ t("faq.upgradeNote") }}
                </div>

                <div v-if="faq.support" class="mt-4 grid gap-2 sm:grid-cols-2">
                  <div class="flex items-center gap-3 rounded-xl bg-emerald-50 px-3.5 py-3 ring-1 ring-emerald-100">
                    <span class="grid size-8 shrink-0 place-items-center rounded-lg bg-white text-emerald-600 shadow-sm">
                      <MessageCircle :size="14" />
                    </span>
                    <div class="min-w-0">
                      <p class="text-[8px] font-extrabold uppercase tracking-[0.12em] text-emerald-700/60">{{ t("faq.afterSalesWechat") }}</p>
                      <p class="mt-0.5 truncate text-[10px] font-bold text-emerald-900">{{ SUPPORT_CONTACT.wechat }}</p>
                    </div>
                  </div>
                  <a :href="`mailto:${SUPPORT_CONTACT.email}`" class="flex items-center gap-3 rounded-xl bg-slate-50 px-3.5 py-3 ring-1 ring-slate-200 transition hover:ring-brand-200">
                    <span class="grid size-8 shrink-0 place-items-center rounded-lg bg-white text-brand-600 shadow-sm">
                      <Mail :size="14" />
                    </span>
                    <div class="min-w-0">
                      <p class="text-[8px] font-extrabold uppercase tracking-[0.12em] text-slate-400">{{ t("faq.afterSalesEmail") }}</p>
                      <p class="mt-0.5 truncate text-[10px] font-bold text-slate-700">{{ SUPPORT_CONTACT.email }}</p>
                    </div>
                  </a>
                </div>
              </div>
            </div>
          </Transition>
        </article>
      </div>
    </div>
  </section>
</template>
