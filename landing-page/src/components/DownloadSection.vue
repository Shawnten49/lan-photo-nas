<script setup lang="ts">
import {
  Apple,
  ArrowDownToLine,
  Check,
  ChevronDown,
  Download,
  LockKeyhole,
  LoaderCircle,
  Monitor,
  Network,
  ScanQrCode,
  ShieldCheck,
  Smartphone,
  Sparkles,
  TriangleAlert,
  Wifi,
} from "lucide-vue-next";
import QrcodeVue from "qrcode.vue";
import { computed, onMounted, ref } from "vue";
import { useI18n } from "vue-i18n";
import { type DownloadPlatformId } from "../config/links";
import { useDownloadGuard } from "../composables/useDownloadGuard";

const recommendedPlatform = ref<DownloadPlatformId | null>(null);
const { t } = useI18n();
const detectionReady = ref(false);
const androidQrValue = ref("");
const {
  busyPlatform,
  cooldownRemaining,
  downloadError,
  isPreparing,
  requestDownload,
} = useDownloadGuard();

const platforms = computed(() => [
  {
    id: "macos" as const,
    osName: "macOS",
    name: t("download.macName"),
    description: t("download.macDesc"),
    icon: Apple,
    buttonLabel: t("download.macButton"),
    requirement: t("requirements.mac"),
  },
  {
    id: "windows" as const,
    osName: "Windows",
    name: t("download.winName"),
    description: t("download.winDesc"),
    icon: Monitor,
    buttonLabel: t("download.winButton"),
    requirement: t("requirements.win"),
  },
  {
    id: "android" as const,
    osName: "Android",
    name: t("download.androidName"),
    description: t("download.androidDesc"),
    icon: Smartphone,
    buttonLabel: t("download.androidButton"),
    requirement: t("requirements.android"),
  },
]);

const recommendedName = computed(
  () => platforms.value.find((platform) => platform.id === recommendedPlatform.value)?.osName,
);

function detectPlatform(userAgent: string): DownloadPlatformId | null {
  if (/android/i.test(userAgent)) return "android";
  if (/windows/i.test(userAgent)) return "windows";
  if (/macintosh|mac os x/i.test(userAgent)) return "macos";
  return null;
}

onMounted(() => {
  recommendedPlatform.value = detectPlatform(navigator.userAgent);
  detectionReady.value = true;

  const shouldFocusAndroid =
    new URL(window.location.href).searchParams.get("download") === "android";
  const qrUrl = new URL(window.location.href);
  qrUrl.searchParams.set("download", "android");
  qrUrl.hash = "download";
  androidQrValue.value = qrUrl.toString();

  if (shouldFocusAndroid) {
    requestAnimationFrame(() => {
      document.getElementById("download-android")?.scrollIntoView({
        behavior: "smooth",
        block: "center",
      });
    });
  }
});
</script>

<template>
  <section id="download" class="relative overflow-hidden bg-white py-24 sm:py-28 lg:py-32">
    <div class="pointer-events-none absolute inset-x-0 top-0 h-[520px] bg-[radial-gradient(circle_at_50%_0%,rgba(99,102,241,.09),transparent_58%)]" />
    <div class="site-container relative">
      <div class="mx-auto max-w-3xl text-center">
        <p class="eyebrow mb-4 justify-center">
          <span class="grid size-5 place-items-center rounded-full bg-brand-100">
            <Download :size="11" />
          </span>
          {{ t("download.eyebrow") }}
        </p>
        <h2 class="section-title">{{ t("download.title1") }}<span class="text-brand-600">{{ t("download.title2") }}</span></h2>
        <p class="section-copy mx-auto mt-5 max-w-2xl">{{ t("download.description") }}</p>
      </div>

      <div class="mx-auto mt-8 flex max-w-4xl items-center justify-center">
        <div
          class="flex w-full flex-col items-center justify-between gap-3 rounded-2xl border px-4 py-3.5 text-center shadow-sm sm:flex-row sm:text-left"
          :class="recommendedPlatform ? 'border-brand-200 bg-brand-50/80' : 'border-slate-200 bg-slate-50'"
          aria-live="polite"
        >
          <div class="flex items-center gap-3">
            <span
              class="grid size-9 shrink-0 place-items-center rounded-xl"
              :class="recommendedPlatform ? 'bg-brand-600 text-white shadow-blue' : 'bg-white text-slate-400'"
            >
              <Sparkles :size="16" />
            </span>
            <div>
              <p class="text-sm font-extrabold text-ink">
                <template v-if="recommendedPlatform">{{ t("download.recommended", { name: recommendedName }) }}</template>
                <template v-else-if="detectionReady">{{ t("download.choose") }}</template>
                <template v-else>{{ t("download.detecting") }}</template>
              </p>
              <p class="mt-0.5 text-[10px] text-slate-500">
                <template v-if="recommendedPlatform">{{ t("download.detectedHint") }}</template>
                <template v-else>{{ t("download.unknownHint") }}</template>
              </p>
            </div>
          </div>
          <span class="flex items-center gap-1.5 rounded-full bg-white/80 px-3 py-1.5 text-[9px] font-extrabold uppercase tracking-[0.12em] text-brand-700 ring-1 ring-brand-100">
            <LockKeyhole :size="10" />
            {{ t("download.localInstall") }}
          </span>
        </div>
      </div>

      <div class="mt-6 grid items-stretch gap-4 lg:grid-cols-3">
        <article
          v-for="platform in platforms"
          :id="`download-${platform.id}`"
          :key="platform.id"
          class="group relative flex flex-col overflow-hidden rounded-[26px] border bg-white p-5 shadow-card transition duration-300 sm:p-6"
          :class="
            recommendedPlatform === platform.id
              ? '-translate-y-1 border-brand-400 ring-2 ring-brand-500/15'
              : 'border-slate-200/80 hover:-translate-y-1 hover:border-brand-200'
          "
        >
          <div
            v-if="recommendedPlatform === platform.id"
            class="absolute right-4 top-4 rounded-full bg-brand-600 px-2.5 py-1 text-[8px] font-extrabold uppercase tracking-[0.12em] text-white shadow-sm"
          >
            {{ t("download.recommendedBadge") }}
          </div>
          <div
            class="pointer-events-none absolute inset-x-0 top-0 h-24 opacity-70"
            :class="
              platform.id === 'macos'
                ? 'bg-gradient-to-b from-indigo-50 to-transparent'
                : platform.id === 'windows'
                  ? 'bg-gradient-to-b from-sky-50 to-transparent'
                  : 'bg-gradient-to-b from-emerald-50 to-transparent'
            "
          />

          <div class="relative">
            <span
              class="grid size-11 place-items-center rounded-2xl shadow-sm"
              :class="
                platform.id === 'macos'
                  ? 'bg-brand-600 text-white'
                  : platform.id === 'windows'
                    ? 'bg-sky-600 text-white'
                    : 'bg-emerald-600 text-white'
              "
            >
              <component :is="platform.icon" :size="20" />
            </span>
            <h3 class="mt-5 text-lg font-extrabold tracking-[-0.03em] text-ink">{{ platform.name }}</h3>
            <p class="mt-2 min-h-10 text-xs leading-5 text-slate-500">{{ platform.description }}</p>

            <div class="mt-4 flex items-center gap-2 rounded-xl border border-slate-100 bg-slate-50/80 px-3 py-2.5">
              <Check :size="12" class="shrink-0 text-emerald-600" :stroke-width="3" />
              <p class="text-[10px] font-bold leading-4 text-slate-600">{{ platform.requirement }}</p>
            </div>
          </div>

          <div class="relative mt-5 flex flex-1 flex-col">
            <button
              type="button"
              class="flex w-full items-center justify-center gap-2 rounded-xl px-4 py-3.5 text-xs font-extrabold transition duration-200 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 disabled:cursor-not-allowed disabled:opacity-65"
              :class="
                recommendedPlatform === platform.id
                  ? 'bg-brand-600 text-white shadow-blue hover:bg-brand-700 focus-visible:outline-brand-600'
                  : 'bg-ink text-white hover:bg-brand-700 focus-visible:outline-ink'
              "
              :disabled="!!busyPlatform || cooldownRemaining(platform.id) > 0"
              :aria-busy="isPreparing(platform.id)"
              @click="requestDownload(platform.id)"
            >
              <LoaderCircle v-if="isPreparing(platform.id)" :size="15" class="animate-spin" />
              <ArrowDownToLine v-else :size="15" />
              <template v-if="isPreparing(platform.id)">{{ t("download.creating") }}</template>
              <template v-else-if="cooldownRemaining(platform.id) > 0">
                {{ t("download.cooldown", { seconds: cooldownRemaining(platform.id) }) }}
              </template>
              <template v-else>{{ platform.buttonLabel }}</template>
            </button>

            <details v-if="platform.id === 'macos'" class="group/tip mt-3 rounded-xl border border-slate-100 bg-slate-50/70">
              <summary class="flex cursor-pointer list-none items-center justify-between gap-3 px-3 py-3 text-[10px] font-bold text-slate-600 marker:hidden">
                {{ t("download.macTipTitle") }}
                <ChevronDown :size="13" class="shrink-0 text-slate-400 transition group-open/tip:rotate-180" />
              </summary>
              <div class="border-t border-slate-100 px-3 py-3 text-[10px] leading-5 text-slate-500">
                {{ t("download.macTipBody") }}
              </div>
            </details>

            <details v-else-if="platform.id === 'windows'" class="group/tip mt-3 rounded-xl border border-slate-100 bg-slate-50/70">
              <summary class="flex cursor-pointer list-none items-center justify-between gap-3 px-3 py-3 text-[10px] font-bold text-slate-600 marker:hidden">
                {{ t("download.winTipTitle") }}
                <ChevronDown :size="13" class="shrink-0 text-slate-400 transition group-open/tip:rotate-180" />
              </summary>
              <div class="border-t border-slate-100 px-3 py-3">
                <div class="mb-3 rounded-lg border border-sky-100 bg-white p-2.5 shadow-sm">
                  <div class="mb-2 flex items-center gap-1.5 border-b border-slate-100 pb-2">
                    <ShieldCheck :size="11" class="text-sky-600" />
                    <span class="text-[8px] font-extrabold text-slate-700">{{ t("download.firewallTitle") }}</span>
                  </div>
                  <div class="flex items-center justify-between gap-2">
                    <div class="flex items-center gap-1.5">
                      <Network :size="10" class="text-slate-400" />
                      <span class="text-[8px] font-semibold text-slate-600">LanPhotoNAS</span>
                    </div>
                    <div class="flex gap-1">
                      <span class="rounded bg-emerald-50 px-1.5 py-0.5 text-[7px] font-bold text-emerald-700">{{ t("download.privateNetwork") }}</span>
                      <span class="rounded bg-slate-100 px-1.5 py-0.5 text-[7px] font-bold text-slate-400">{{ t("download.publicNetwork") }}</span>
                    </div>
                  </div>
                </div>
                <p class="text-[10px] leading-5 text-slate-500">{{ t("download.firewallBody") }}</p>
              </div>
            </details>

            <div v-else class="mt-3 flex items-center gap-3 rounded-xl border border-emerald-100 bg-emerald-50/70 p-3">
              <div class="grid size-[82px] shrink-0 place-items-center rounded-xl bg-white p-1.5 shadow-sm">
                <QrcodeVue
                  v-if="androidQrValue"
                  :value="androidQrValue"
                  :size="72"
                  level="M"
                  render-as="svg"
                  foreground="#0a1020"
                  background="#ffffff"
                  class="size-full"
                  :aria-label="t('download.qrAria')"
                />
                <span v-else class="size-7 animate-pulse rounded-md bg-slate-200" />
              </div>
              <div>
                <p class="flex items-center gap-1.5 text-[10px] font-extrabold text-emerald-900">
                  <ScanQrCode :size="12" />
                  {{ t("download.qrTitle") }}
                </p>
                <p class="mt-1 text-[9px] leading-4 text-emerald-800/65">{{ t("download.qrBody") }}</p>
              </div>
            </div>
          </div>
        </article>
      </div>

      <div v-if="downloadError" class="mx-auto mt-4 flex max-w-2xl items-start gap-2.5 rounded-xl border border-rose-100 bg-rose-50 px-4 py-3 text-[11px] leading-5 text-rose-700" role="alert">
        <TriangleAlert :size="14" class="mt-0.5 shrink-0" />
        {{ downloadError }}
      </div>

      <div class="mt-6 flex flex-wrap items-center justify-center gap-x-7 gap-y-3 text-[10px] font-semibold text-slate-400">
        <span class="flex items-center gap-1.5"><ShieldCheck :size="12" class="text-emerald-500" />{{ t("download.rateLimited") }}</span>
        <span class="flex items-center gap-1.5"><Wifi :size="12" class="text-brand-500" />{{ t("download.sameLan") }}</span>
        <a href="#faq" class="font-bold text-slate-500 transition hover:text-brand-600">{{ t("download.help") }}</a>
      </div>
    </div>
  </section>
</template>
