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
import { SYSTEM_REQUIREMENTS, type DownloadPlatformId } from "../config/links";
import { useDownloadGuard } from "../composables/useDownloadGuard";

const recommendedPlatform = ref<DownloadPlatformId | null>(null);
const detectionReady = ref(false);
const androidQrValue = ref("");
const {
  busyPlatform,
  cooldownRemaining,
  downloadError,
  isPreparing,
  requestDownload,
} = useDownloadGuard();

const platforms = [
  {
    id: "macos" as const,
    osName: "macOS",
    name: "macOS 桌面端",
    description: "常驻系统托盘，把旧 Mac 变成安静运行的家庭相册中心。",
    icon: Apple,
    buttonLabel: "下载 macOS 版",
    requirement: SYSTEM_REQUIREMENTS.macOS,
  },
  {
    id: "windows" as const,
    osName: "Windows",
    name: "Windows 桌面端",
    description: "适合作为家庭热存储主机，支持 Windows 10 与 Windows 11。",
    icon: Monitor,
    buttonLabel: "下载 Windows 版",
    requirement: SYSTEM_REQUIREMENTS.Windows,
  },
  {
    id: "android" as const,
    osName: "Android",
    name: "Android 手机端",
    description: "自动发现局域网服务，支持后台备份、断点续传与一键释放空间。",
    icon: Smartphone,
    buttonLabel: "下载 Android APK",
    requirement: SYSTEM_REQUIREMENTS.Android,
  },
];

const recommendedName = computed(
  () => platforms.find((platform) => platform.id === recommendedPlatform.value)?.osName,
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
          下载中心
        </p>
        <h2 class="section-title">选择你的设备，<span class="text-brand-600">几分钟完成部署</span></h2>
        <p class="section-copy mx-auto mt-5 max-w-2xl">桌面端负责存储与整理，手机端负责采集和备份。下载免费体验版，即可开始搭建自己的局域网相册。</p>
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
                <template v-if="recommendedPlatform">已为您推荐适配版本 · {{ recommendedName }}</template>
                <template v-else-if="detectionReady">请选择适合你的设备版本</template>
                <template v-else>正在识别你的设备…</template>
              </p>
              <p class="mt-0.5 text-[10px] text-slate-500">
                <template v-if="recommendedPlatform">根据当前系统自动识别，下方对应卡片已高亮</template>
                <template v-else>未识别系统类型，不影响下载任意平台版本</template>
              </p>
            </div>
          </div>
          <span class="flex items-center gap-1.5 rounded-full bg-white/80 px-3 py-1.5 text-[9px] font-extrabold uppercase tracking-[0.12em] text-brand-700 ring-1 ring-brand-100">
            <LockKeyhole :size="10" />
            本地安装 · 不上传账号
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
            推荐版本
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
              <template v-if="isPreparing(platform.id)">正在创建下载任务…</template>
              <template v-else-if="cooldownRemaining(platform.id) > 0">
                {{ cooldownRemaining(platform.id) }} 秒后可再次下载
              </template>
              <template v-else>{{ platform.buttonLabel }}</template>
            </button>

            <details v-if="platform.id === 'macos'" class="group/tip mt-3 rounded-xl border border-slate-100 bg-slate-50/70">
              <summary class="flex cursor-pointer list-none items-center justify-between gap-3 px-3 py-3 text-[10px] font-bold text-slate-600 marker:hidden">
                首次打开提示“已损坏 / 未知开发者”？
                <ChevronDown :size="13" class="shrink-0 text-slate-400 transition group-open/tip:rotate-180" />
              </summary>
              <div class="border-t border-slate-100 px-3 py-3 text-[10px] leading-5 text-slate-500">
                先在 Finder 中右键应用并选择“打开”；若仍被拦截，前往“系统设置 → 隐私与安全性”，在安全区域点击“仍要打开”。
              </div>
            </details>

            <details v-else-if="platform.id === 'windows'" class="group/tip mt-3 rounded-xl border border-slate-100 bg-slate-50/70">
              <summary class="flex cursor-pointer list-none items-center justify-between gap-3 px-3 py-3 text-[10px] font-bold text-slate-600 marker:hidden">
                Windows 防火墙首次连接提示
                <ChevronDown :size="13" class="shrink-0 text-slate-400 transition group-open/tip:rotate-180" />
              </summary>
              <div class="border-t border-slate-100 px-3 py-3">
                <div class="mb-3 rounded-lg border border-sky-100 bg-white p-2.5 shadow-sm">
                  <div class="mb-2 flex items-center gap-1.5 border-b border-slate-100 pb-2">
                    <ShieldCheck :size="11" class="text-sky-600" />
                    <span class="text-[8px] font-extrabold text-slate-700">Windows Defender 防火墙</span>
                  </div>
                  <div class="flex items-center justify-between gap-2">
                    <div class="flex items-center gap-1.5">
                      <Network :size="10" class="text-slate-400" />
                      <span class="text-[8px] font-semibold text-slate-600">LanPhotoNAS</span>
                    </div>
                    <div class="flex gap-1">
                      <span class="rounded bg-emerald-50 px-1.5 py-0.5 text-[7px] font-bold text-emerald-700">专用 ✓</span>
                      <span class="rounded bg-slate-100 px-1.5 py-0.5 text-[7px] font-bold text-slate-400">公用 —</span>
                    </div>
                  </div>
                </div>
                <p class="text-[10px] leading-5 text-slate-500">首次启动时，在防火墙弹窗中勾选“专用网络”并允许访问，手机才能发现电脑服务。</p>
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
                  aria-label="Android APK 下载二维码"
                />
                <span v-else class="size-7 animate-pulse rounded-md bg-slate-200" />
              </div>
              <div>
                <p class="flex items-center gap-1.5 text-[10px] font-extrabold text-emerald-900">
                  <ScanQrCode :size="12" />
                  手机扫码打开下载页
                </p>
                <p class="mt-1 text-[9px] leading-4 text-emerald-800/65">电脑浏览官网时，用 Android 手机扫码打开本页，再点击下载按钮获取 APK。</p>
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
        <span class="flex items-center gap-1.5"><ShieldCheck :size="12" class="text-emerald-500" />下载请求受频率限制，安装包不收集照片与隐私数据</span>
        <span class="flex items-center gap-1.5"><Wifi :size="12" class="text-brand-500" />手机与电脑需处于同一局域网</span>
        <a href="#faq" class="font-bold text-slate-500 transition hover:text-brand-600">安装遇到问题？查看常见问题 →</a>
      </div>
    </div>
  </section>
</template>
