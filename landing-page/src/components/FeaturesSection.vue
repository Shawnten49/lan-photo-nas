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
            核心能力
          </p>
          <h2 class="section-title max-w-3xl">
            <span class="block">一座真正属于你的相册中心，</span>
            <span class="block text-brand-600">安静地在家里运转</span>
          </h2>
        </div>
        <p class="section-copy max-w-xl lg:justify-self-end">
          从手机备份、原图归档到断点续传，每个细节都围绕一个目标设计：<strong class="font-bold text-ink">数据始终在你的掌控中。</strong>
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
                Atomic migration
              </span>
            </div>
            <h3 class="mt-7 text-2xl font-extrabold tracking-[-0.035em]">三级冷热存储流转</h3>
            <p class="mt-3 max-w-lg text-sm leading-6 text-slate-400">
              从电脑迁移到移动硬盘，严格执行「复制 → SHA256 校验 → 切换路径 → 删除原件」，每一步都有据可查。
            </p>

            <div class="mt-auto pt-8">
              <div class="rounded-2xl border border-white/10 bg-white/[0.055] p-3 backdrop-blur-sm">
                <div class="grid grid-cols-[1fr_20px_1fr_20px_1fr_20px_1fr] items-center gap-1">
                  <div class="rounded-xl bg-white px-2 py-2.5 text-center text-ink">
                    <Copy :size="13" class="mx-auto mb-1.5 text-brand-600" />
                    <p class="text-[9px] font-extrabold">复制</p>
                  </div>
                  <ArrowRight :size="11" class="mx-auto text-indigo-300" />
                  <div class="rounded-xl bg-white px-2 py-2.5 text-center text-ink">
                    <ShieldCheck :size="13" class="mx-auto mb-1.5 text-brand-600" />
                    <p class="text-[9px] font-extrabold">校验</p>
                  </div>
                  <ArrowRight :size="11" class="mx-auto text-indigo-300" />
                  <div class="rounded-xl bg-white px-2 py-2.5 text-center text-ink">
                    <HardDrive :size="13" class="mx-auto mb-1.5 text-brand-600" />
                    <p class="text-[9px] font-extrabold">切换</p>
                  </div>
                  <ArrowRight :size="11" class="mx-auto text-indigo-300" />
                  <div class="rounded-xl border border-white/10 bg-white/10 px-2 py-2.5 text-center">
                    <Trash2 :size="13" class="mx-auto mb-1.5 text-indigo-200" />
                    <p class="text-[9px] font-extrabold text-white">清理</p>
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
            <h3 class="mt-7 max-w-sm text-2xl font-extrabold tracking-[-0.035em] text-ink">拔掉移动硬盘，<br />也能秒开看图</h3>
            <p class="mt-3 max-w-sm text-sm leading-6 text-slate-600">
              元数据与 WebP 缩略图始终留在电脑。冷备盘离线，历史相册依然完整可浏览。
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
              硬盘离线 · 浏览正常
            </div>
          </div>
        </article>

        <article class="group overflow-hidden rounded-[24px] border border-slate-200/80 bg-white p-6 shadow-card transition hover:-translate-y-1 hover:border-brand-200 lg:col-span-4">
          <div class="flex items-center justify-between">
            <span class="grid size-10 place-items-center rounded-xl bg-indigo-50 text-brand-600">
              <CalendarDays :size="19" />
            </span>
            <span class="text-[9px] font-extrabold uppercase tracking-[0.15em] text-slate-400">Event intelligent</span>
          </div>
          <h3 class="mt-6 text-lg font-extrabold tracking-[-0.025em] text-ink">智能事件归档</h3>
          <p class="mt-2 text-sm leading-6 text-slate-500">按日期自动识别事件，照片不再散落在混乱的月份文件夹里。</p>

          <div class="relative mt-6 space-y-2">
            <div class="flex items-center gap-3 rounded-xl border border-brand-100 bg-brand-50/80 px-3 py-2.5">
              <span class="grid size-8 shrink-0 place-items-center rounded-lg bg-brand-600 text-white">
                <Archive :size="14" />
              </span>
              <div class="min-w-0">
                <p class="truncate text-[11px] font-extrabold text-ink">20261120-北京旅游</p>
                <p class="text-[9px] text-slate-400">24 张照片 · 1 段视频</p>
              </div>
            </div>
            <div class="flex items-center gap-3 rounded-xl border border-slate-100 px-3 py-2.5">
              <span class="grid size-8 shrink-0 place-items-center rounded-lg bg-slate-100 text-slate-400">
                <CalendarDays :size="14" />
              </span>
              <div class="min-w-0">
                <p class="truncate text-[11px] font-bold text-slate-600">202611-日常记录</p>
                <p class="text-[9px] text-slate-400">其余照片自动按月归类</p>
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
              4 线程
            </span>
          </div>
          <h3 class="mt-6 text-lg font-extrabold tracking-[-0.025em] text-ink">多线程分片断点续传</h3>
          <p class="mt-2 text-sm leading-6 text-slate-500">4MB 分片并发上传，中断也能接着来。4K 视频同样轻松处理。</p>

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
              <span>SHA256 秒传防重</span>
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
              系统级授权
            </span>
          </div>
          <h3 class="mt-6 text-lg font-extrabold tracking-[-0.025em] text-ink">一键释放手机空间</h3>
          <p class="mt-2 text-sm leading-6 text-slate-500">只清理已由服务端确认入库的本地文件，并调用 Android 原生删除授权。</p>

          <div class="mt-6 flex items-center gap-5 rounded-2xl border border-white bg-white/80 p-4 shadow-sm">
            <div class="relative grid size-[76px] shrink-0 place-items-center rounded-full" style="background: conic-gradient(#4f46e5 0 73%, #e8eaf2 73% 100%)">
              <div class="grid size-[58px] place-items-center rounded-full bg-white text-center">
                <div>
                  <p class="text-lg font-extrabold leading-none tracking-[-0.05em] text-ink">73%</p>
                  <p class="mt-1 text-[7px] font-bold text-slate-400">可安全释放</p>
                </div>
              </div>
            </div>
            <div class="min-w-0 flex-1 space-y-2">
              <div class="flex justify-between text-[9px] font-semibold">
                <span class="text-slate-500">已备份到 NAS</span>
                <span class="font-extrabold text-brand-600">2,134 项</span>
              </div>
              <div class="h-1.5 overflow-hidden rounded-full bg-slate-100">
                <div class="h-full w-[73%] rounded-full bg-brand-500" />
              </div>
              <div class="flex justify-between text-[8px] text-slate-400">
                <span>预计释放 18.6 GB</span>
                <span>操作可确认</span>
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
                <span class="text-[10px] font-extrabold uppercase tracking-[0.16em] text-brand-600">Zero config connection</span>
              </div>
              <h3 class="mt-5 text-xl font-extrabold tracking-[-0.03em] text-ink sm:text-2xl">零配置发现与扫码秒连</h3>
              <p class="mt-2 max-w-lg text-sm leading-6 text-slate-500">
                mDNS 自动发现局域网服务，跨网段时再扫二维码。主界面不常驻 IP 输入框，连接一次，之后自动重连。
              </p>
              <div class="mt-5 flex flex-wrap gap-2">
                <span class="rounded-full border border-slate-200 bg-white px-3 py-1.5 text-[10px] font-bold text-slate-600">mDNS 自动广播</span>
                <span class="rounded-full border border-slate-200 bg-white px-3 py-1.5 text-[10px] font-bold text-slate-600">2 秒连接探测</span>
                <span class="rounded-full border border-slate-200 bg-white px-3 py-1.5 text-[10px] font-bold text-slate-600">跨网段扫码兜底</span>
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
                发现 LanPhotoNAS · 192.168.1.8
              </div>
            </div>
          </div>
        </article>
      </div>
    </div>
  </section>
</template>
