<script setup lang="ts">
import {
  Check,
  Crown,
  ExternalLink,
  HardDrive,
  History,
  Infinity,
  KeyRound,
  LoaderCircle,
  Smartphone,
  Sparkles,
  X,
} from "lucide-vue-next";
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { useToast } from "../composables/useToast";
import { useLicenseStore } from "../stores/license";

const CHINESE_PURCHASE_URL = "https://photo.shawn99.top/buy-direct/";
const INTERNATIONAL_PURCHASE_URL =
  "https://photo.shawn99.top/buy-en/";
const license = useLicenseStore();
const toast = useToast();
const { t, locale } = useI18n();
const licenseKey = ref("");
const success = ref(false);
const celebrating = ref(false);
let closeTimer: number | undefined;

const status = computed(() => license.state.status);
const isPro = computed(() => Boolean(status.value?.is_pro));
const used = computed(() => status.value?.current_count ?? 0);
const limit = computed(() => status.value?.trial_limit ?? 100);
const isChinese = computed(() => locale.value === "zh");

const confetti = Array.from({ length: 34 }, (_, index) => ({
  id: index,
  left: `${(index * 37) % 100}%`,
  delay: `${(index % 9) * 0.045}s`,
  color: ["#d9a441", "#3e8b5d", "#e66c4d", "#6b8fb3", "#f0cf75"][index % 5],
  rotate: `${(index * 53) % 180}deg`,
}));

watch(
  () => license.state.modalOpen,
  (open) => {
    if (!open) {
      success.value = false;
      celebrating.value = false;
    }
  },
);

function close(): void {
  if (closeTimer) window.clearTimeout(closeTimer);
  success.value = false;
  celebrating.value = false;
  license.closeModal();
  licenseKey.value = "";
}

async function submit(): Promise<void> {
  if (!licenseKey.value.trim() || license.state.activating) return;
  try {
    await license.activateLicense(licenseKey.value);
    success.value = true;
    celebrating.value = true;
    toast.success(t("license.toastTitle"), t("license.toastBody"));
    closeTimer = window.setTimeout(() => {
      celebrating.value = false;
      close();
    }, 1_650);
  } catch {
    // The store exposes the server validation message in the form.
  }
}

onBeforeUnmount(() => {
  if (closeTimer) window.clearTimeout(closeTimer);
});
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div
        v-if="license.state.modalOpen"
        class="fixed inset-0 z-[82] grid place-items-center overflow-y-auto bg-ink/55 p-4 backdrop-blur-sm"
        @click.self="close"
      >
        <section
          class="relative w-full max-w-3xl overflow-hidden rounded-[32px] bg-[#f8f9f5] shadow-float"
          aria-modal="true"
          role="dialog"
        >
          <button
            type="button"
            class="absolute right-5 top-5 z-30 grid h-9 w-9 place-items-center rounded-full bg-white/10 text-white/70 transition hover:bg-white/20 hover:text-white"
            :aria-label="t('license.close')"
            data-testid="license-modal-close"
            @click.prevent.stop="close"
          >
            <X :size="18" />
          </button>

          <div
            v-if="celebrating"
            class="pointer-events-none absolute inset-0 z-20 overflow-hidden"
          >
            <span
              v-for="piece in confetti"
              :key="piece.id"
              class="license-confetti"
              :style="{
                left: piece.left,
                animationDelay: piece.delay,
                backgroundColor: piece.color,
                transform: `rotate(${piece.rotate})`,
              }"
            />
          </div>

          <header class="relative overflow-hidden border-b border-black/[0.06] bg-[#17201c] px-6 py-7 text-white sm:px-8">
            <div class="pointer-events-none absolute -right-10 -top-20 h-56 w-56 rounded-full border-[34px] border-white/[0.05]" />
            <div class="relative z-10 flex items-start justify-between gap-5 pr-12">
              <div class="flex gap-4">
                <div class="grid h-12 w-12 shrink-0 place-items-center rounded-2xl bg-[#d9b45d] text-[#2e2a1b]">
                  <Crown :size="23" />
                </div>
                <div>
                  <p class="text-[10px] font-bold uppercase tracking-[0.2em] text-[#d9c68c]">
                    {{ t("license.membership") }}
                  </p>
                  <h2 class="mt-2 text-2xl font-bold tracking-[-0.035em]">
                    {{ isPro ? t("license.pro") : t("license.upgradeTitle") }}
                  </h2>
                  <p class="mt-2 max-w-xl text-xs leading-relaxed text-white/48">
                    {{ t("license.upgradeBody") }}
                  </p>
                </div>
              </div>
            </div>
          </header>

          <div class="max-h-[calc(100vh-170px)] overflow-y-auto p-5 sm:p-8">
            <div
              v-if="license.state.guideMessage"
              class="mb-5 rounded-2xl border border-amber-200 bg-amber-50 px-4 py-3 text-xs leading-relaxed text-amber-900"
            >
              {{ license.state.guideMessage }}
            </div>

            <div class="grid gap-3 sm:grid-cols-2">
              <div class="rounded-[24px] border border-black/[0.07] bg-white p-5">
                <div class="flex items-center justify-between">
                  <div>
                    <p class="text-[10px] font-bold uppercase tracking-[0.16em] text-black/35">{{ t("license.freePlan") }}</p>
                    <h3 class="mt-2 text-lg font-bold">{{ t("license.freeTier") }}</h3>
                  </div>
                  <span class="rounded-full bg-black/[0.05] px-2.5 py-1 text-[10px] font-bold text-black/45">
                    {{ used }} / {{ limit }}
                  </span>
                </div>
                <div class="mt-5 space-y-3 text-xs text-black/58">
                  <p class="flex items-center gap-2"><Check :size="14" class="text-moss-600" />{{ t("license.benefitDiscovery") }}</p>
                  <p class="flex items-center gap-2"><Check :size="14" class="text-moss-600" />{{ t("license.benefitGallery") }}</p>
                  <p class="flex items-center gap-2"><Check :size="14" class="text-moss-600" />{{ t("license.benefitAutoArchive") }}</p>
                  <p class="flex items-center gap-2"><X :size="14" class="text-black/25" />{{ t("license.limitFiles", { limit }) }}</p>
                  <p class="flex items-center gap-2"><X :size="14" class="text-black/25" />{{ t("license.benefitCold") }}</p>
                  <p class="flex items-center gap-2"><X :size="14" class="text-black/25" />{{ t("license.benefitLegacy") }}</p>
                </div>
              </div>

              <div class="relative overflow-hidden rounded-[24px] border border-[#d9b45d]/50 bg-[#fffaf0] p-5">
                <div class="absolute -right-8 -top-8 h-24 w-24 rounded-full bg-[#d9b45d]/15" />
                <div class="relative">
                  <div class="flex items-center justify-between">
                    <div>
                      <p class="text-[10px] font-bold uppercase tracking-[0.16em] text-[#9b7524]">{{ t("license.oneTime") }}</p>
                      <h3 class="mt-2 text-lg font-bold">{{ t("license.lifetime") }}</h3>
                    </div>
                    <Sparkles :size="21" class="text-[#b88928]" />
                  </div>
                  <div class="mt-5 space-y-3 text-xs text-black/65">
                    <p class="flex items-center gap-2"><Infinity :size="14" class="text-[#a57b23]" />{{ t("license.unlimitedBackup") }}</p>
                    <p class="flex items-center gap-2"><HardDrive :size="14" class="text-[#a57b23]" />{{ t("license.benefitCold") }}</p>
                    <p class="flex items-center gap-2"><History :size="14" class="text-[#a57b23]" />{{ t("license.benefitLegacy") }}</p>
                    <p class="flex items-center gap-2"><Smartphone :size="14" class="text-[#a57b23]" />{{ t("license.unlimitedDevices") }}</p>
                    <p class="flex items-center gap-2"><Check :size="14" class="text-[#a57b23]" />{{ t("license.longTerm") }}</p>
                  </div>
                </div>
              </div>
            </div>

            <a
              :href="isChinese ? CHINESE_PURCHASE_URL : INTERNATIONAL_PURCHASE_URL"
              target="_blank"
              rel="noopener noreferrer"
              class="mt-5 flex w-full items-center justify-center gap-2 rounded-2xl bg-[#17201c] px-5 py-3.5 text-sm font-bold text-white transition hover:bg-[#24352b]"
            >
              <Crown :size="16" class="text-[#e2c676]" />
              {{ isChinese ? t("license.chinesePurchase") : t("license.overseasPurchase") }}
              <ExternalLink :size="14" class="text-white/45" />
            </a>
            <p class="mt-2 text-center text-[10px] leading-relaxed text-black/38">
              {{ isChinese ? t("license.chinesePurchaseGuide") : t("license.internationalPurchaseGuide") }}
            </p>

            <div class="mt-7 rounded-[24px] border border-black/[0.07] bg-white p-5">
              <div class="flex items-start gap-3">
                <div class="grid h-9 w-9 shrink-0 place-items-center rounded-xl bg-moss-500/10 text-moss-700">
                  <KeyRound :size="17" />
                </div>
                <div>
                  <h3 class="text-sm font-bold">{{ t("license.haveKey") }}</h3>
                  <p class="mt-1 text-xs leading-relaxed text-black/42">
                    {{ t("license.keyHint") }}
                  </p>
                </div>
              </div>
              <textarea
                v-model="licenseKey"
                rows="3"
                class="form-input mt-4 resize-none font-mono text-[11px] leading-relaxed"
                placeholder="LPN-eyJpZCI6... . ..."
                :disabled="license.state.activating"
                @keydown.meta.enter.prevent="submit"
                @keydown.ctrl.enter.prevent="submit"
              />
              <p
                v-if="license.state.error"
                class="mt-2 rounded-xl bg-red-50 px-3 py-2 text-xs leading-relaxed text-red-600"
              >
                {{ license.state.error }}
              </p>
              <button
                class="primary-button mt-4 w-full"
                :disabled="!licenseKey.trim() || license.state.activating"
                @click="submit"
              >
                <LoaderCircle v-if="license.state.activating" :size="16" class="animate-spin" />
                <Sparkles v-else :size="16" />
                {{ license.state.activating ? t("license.activating") : t("license.activate") }}
              </button>
            </div>

            <p
              v-if="success"
              class="mt-4 rounded-2xl bg-emerald-50 px-4 py-3 text-center text-sm font-bold text-emerald-800"
            >
              {{ t("license.success") }}
            </p>
          </div>
        </section>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.license-confetti {
  position: absolute;
  top: -12px;
  width: 7px;
  height: 13px;
  border-radius: 2px;
  animation: license-confetti-fall 1.25s cubic-bezier(0.2, 0.75, 0.35, 1) forwards;
}

@keyframes license-confetti-fall {
  0% {
    opacity: 1;
    transform: translate3d(0, -16px, 0) rotate(0deg);
  }
  100% {
    opacity: 0;
    transform: translate3d(18px, 580px, 0) rotate(460deg);
  }
}
</style>
