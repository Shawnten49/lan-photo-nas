<script setup lang="ts">
import { ArrowRight, Check, Gift, HardDrive, Infinity, Layers3, ShieldCheck, Smartphone, Sparkles } from "lucide-vue-next";
import { PURCHASE_URL } from "../config/links";

const freeFeatures = [
  "包含全部基础相册功能",
  "免费备份最多 100 个照片 / 视频",
  "局域网浏览、上传与缩略图",
  "自动按月归档与多成员隔离",
  "无需注册，下载后直接体验",
];

const proFeatures = [
  {
    icon: Infinity,
    title: "无限备份数量",
    description: "解除免费版 100 个媒体文件限制",
  },
  {
    icon: HardDrive,
    title: "外接移动硬盘冷归档",
    description: "冷数据迁移、离线识别与 SHA256 原子校验",
  },
  {
    icon: Layers3,
    title: "历史老图库无损接管",
    description: "扫描已有照片目录，保留原文件与目录结构",
  },
  {
    icon: Smartphone,
    title: "不限手机设备接入",
    description: "家庭成员与多台手机可同时连接同一服务",
  },
];
</script>

<template>
  <section id="pricing" class="relative overflow-hidden bg-[#f7f8fc] py-24 sm:py-28 lg:py-32">
    <div class="pointer-events-none absolute left-1/2 top-0 size-[560px] -translate-x-1/2 rounded-full bg-indigo-200/30 blur-3xl" />
    <div class="pointer-events-none absolute inset-0 opacity-40 [background-image:radial-gradient(#c7d2fe_1px,transparent_1px)] [background-size:28px_28px] [mask-image:radial-gradient(ellipse_at_top,black,transparent_62%)]" />

    <div class="site-container relative">
      <div class="mx-auto mb-12 max-w-3xl text-center">
        <p class="eyebrow mb-4 justify-center">
          <span class="grid size-5 place-items-center rounded-full bg-brand-100"><Sparkles :size="11" /></span>
          版本与权益
        </p>
        <h2 class="section-title">先免费体验，再决定是否买断</h2>
        <p class="section-copy mx-auto mt-5 max-w-2xl">没有订阅，没有容量税，也没有到期后锁住照片的套路。一次购买，长期使用。</p>
      </div>

      <div class="mx-auto grid max-w-5xl items-stretch gap-5 lg:grid-cols-2">
        <article class="flex flex-col rounded-[28px] border border-slate-200 bg-white p-6 shadow-card sm:p-8">
          <div class="flex items-start justify-between gap-4">
            <div class="flex items-center gap-3">
              <span class="grid size-11 place-items-center rounded-2xl bg-slate-100 text-slate-600">
                <Gift :size="20" />
              </span>
              <div>
                <h3 class="text-lg font-extrabold tracking-[-0.025em] text-ink">免费体验版</h3>
                <p class="mt-0.5 text-[10px] font-semibold text-slate-400">适合先验证你的本地相册工作流</p>
              </div>
            </div>
            <span class="rounded-full bg-slate-100 px-2.5 py-1 text-[8px] font-extrabold uppercase tracking-[0.12em] text-slate-500">Free</span>
          </div>

          <div class="mt-8 flex items-end gap-2">
            <span class="text-5xl font-extrabold tracking-[-0.07em] text-ink">¥0</span>
            <span class="mb-1.5 text-xs font-semibold text-slate-400">/ 永久免费</span>
          </div>
          <p class="mt-3 text-sm leading-6 text-slate-500">无需注册，下载即可使用。适合备份手机近期照片，或先体验完整的局域网浏览流程。</p>

          <div class="my-7 h-px bg-slate-100" />
          <ul class="space-y-4">
            <li v-for="feature in freeFeatures" :key="feature" class="flex items-start gap-3 text-[13px] font-medium text-slate-600">
              <span class="mt-0.5 grid size-5 shrink-0 place-items-center rounded-full bg-slate-100 text-slate-500">
                <Check :size="11" :stroke-width="3" />
              </span>
              {{ feature }}
            </li>
          </ul>

          <div class="mt-auto pt-8">
            <a href="#download" class="button-secondary w-full">
              免费下载体验版
              <ArrowRight :size="15" />
            </a>
            <p class="mt-3 text-center text-[9px] text-slate-400">免费版媒体记录总数上限为 100 条</p>
          </div>
        </article>

        <article class="relative overflow-hidden rounded-[28px] border-2 border-brand-500 bg-white p-6 shadow-[0_28px_75px_-28px_rgba(79,70,229,.42)] sm:p-8">
          <div class="pointer-events-none absolute -right-20 -top-20 size-64 rounded-full bg-indigo-100/70 blur-2xl" />
          <div class="absolute right-5 top-5 rounded-full bg-brand-600 px-3 py-1.5 text-[8px] font-extrabold uppercase tracking-[0.14em] text-white shadow-blue">
            推荐 · 一次性买断
          </div>

          <div class="relative flex items-start gap-3">
            <span class="grid size-11 place-items-center rounded-2xl bg-brand-600 text-white shadow-blue">
              <ShieldCheck :size="20" />
            </span>
            <div>
              <h3 class="text-lg font-extrabold tracking-[-0.025em] text-ink">终身专业版</h3>
              <p class="mt-0.5 text-[10px] font-semibold text-brand-600">完整解锁三级存储与历史图库能力</p>
            </div>
          </div>

          <div class="relative mt-8 flex flex-wrap items-end gap-x-3 gap-y-2">
            <span class="text-5xl font-extrabold tracking-[-0.07em] text-ink">¥39</span>
            <div class="mb-1.5">
              <p class="text-[10px] font-bold uppercase tracking-[0.14em] text-brand-600">早鸟价</p>
              <p class="text-xs font-semibold text-slate-400">原价 <span class="line-through decoration-slate-300">¥99</span></p>
            </div>
            <span class="mb-1.5 rounded-md bg-brand-50 px-2 py-1 text-[9px] font-extrabold text-brand-700">一次买断</span>
          </div>

          <p class="relative mt-4 max-w-lg text-sm leading-6 text-slate-500">适合建立长期家庭相册中心。授权离线验证，激活码换电脑后可重新输入。</p>

          <div class="relative my-7 h-px bg-slate-100" />
          <div class="relative grid gap-4 sm:grid-cols-2">
            <div v-for="feature in proFeatures" :key="feature.title" class="flex items-start gap-2.5">
              <span class="mt-0.5 grid size-6 shrink-0 place-items-center rounded-lg bg-brand-50 text-brand-600">
                <component :is="feature.icon" :size="12" />
              </span>
              <div>
                <p class="text-[12px] font-extrabold leading-5 text-ink">{{ feature.title }}</p>
                <p class="mt-0.5 text-[9px] leading-4 text-slate-400">{{ feature.description }}</p>
              </div>
            </div>
          </div>

          <div class="relative mt-auto pt-8">
            <a
              href="/buy-direct/"
              class="mb-3 flex w-full items-center justify-center gap-2 rounded-xl border-2 border-[#07C160] bg-[#f4fff9] px-5 py-3.5 text-sm font-extrabold text-[#058a45] transition duration-200 hover:-translate-y-0.5 hover:bg-[#e9fff3] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-[#07C160]"
            >
              个人直购获取激活码
              <span class="rounded-full bg-[#07C160]/10 px-2 py-0.5 text-[9px] font-bold text-[#058a45]">微信人工发码</span>
            </a>
            <a
              :href="PURCHASE_URL"
              target="_blank"
              rel="noopener noreferrer"
              class="flex w-full items-center justify-center gap-2 rounded-xl bg-brand-600 px-5 py-4 text-sm font-extrabold text-white shadow-blue transition duration-200 hover:-translate-y-0.5 hover:bg-brand-700 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-brand-600"
            >
              前往面包多购买激活码
              <span aria-hidden="true">➔</span>
            </a>
            <p class="mt-3 flex items-center justify-center gap-1.5 text-center text-[9px] text-slate-400">
              <ShieldCheck :size="10" class="text-emerald-500" />
              两种购买方式均为虚拟卡密，建议先下载免费版充分试用
            </p>
          </div>
        </article>
      </div>
    </div>
  </section>
</template>
