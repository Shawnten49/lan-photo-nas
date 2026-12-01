<script setup lang="ts">
import { ChevronDown, CircleHelp, Download, Mail, MessageCircle, ShieldCheck, Sparkles } from "lucide-vue-next";
import { ref } from "vue";
import { SUPPORT_CONTACT } from "../config/links";

const openIndex = ref<number | null>(0);

const faqs = [
  {
    question: "没有公网 IP 或出门在外能用吗？",
    answer:
      "不能从公网远程访问，这是 LanPhotoNAS 有意坚持的安全边界。系统只在家庭局域网内运行，回家连接 Wi-Fi 后，手机会自动发现电脑并继续备份。它不开放公网入口，也不会把你的电脑暴露到互联网。",
  },
  {
    question: "移动硬盘拔掉后，手机上还能看到里面的照片吗？",
    answer:
      "能浏览缩略图和相册结构，但无法播放已经迁移到硬盘的原始文件。照片索引和 WebP 缩略图保存在电脑热存储中，原图可以迁移到移动硬盘冷归档，因此硬盘离线时历史时间线依然完整可见。",
  },
  {
    question: "买断后换电脑或重装系统怎么办？",
    answer:
      "保留好激活码即可。在新电脑安装 LanPhotoNAS 后重新输入激活码，离线验签成功后会恢复专业版权益。照片文件本身也可以随数据目录一起迁移。",
  },
  {
    question: "支持苹果 iOS 手机吗？",
    answer:
      "目前客户端支持 Android，iPhone 及其他设备可以通过 Safari、Chrome 等浏览器访问全平台 Web 端，完成浏览和部分管理操作。原生 iOS 客户端正在规划中，尚未提供下载。",
  },
  {
    question: "为什么强烈建议先下载免费试用？",
    answer:
      "专业版激活码属于虚拟卡密，一经发出不支持无理由退款。免费体验版已经包含全部基础功能，并允许备份 100 个照片或视频，建议先确认它适合你的电脑、局域网设备和照片目录，再购买专业版。",
    highlight: true,
  },
  {
    question: "遇到安装或防火墙连接问题如何联系售后？",
    answer:
      "请先查看下载卡片中的系统提示；如果问题仍未解决，可通过下方售后渠道联系我们，并附上系统版本、错误截图和当前网络环境。",
    support: true,
  },
];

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
          常见问题
        </p>
        <h2 class="section-title">
          <span class="block">购买之前，</span>
          <span class="block">你可能还想知道</span>
        </h2>
        <p class="section-copy mt-5 max-w-md">从局域网访问、冷存储到授权迁移，这里回答了购买前最关键的 6 个问题。</p>

        <div class="mt-8 rounded-2xl border border-slate-200 bg-slate-50/80 p-4">
          <div class="flex items-start gap-3">
            <span class="grid size-9 shrink-0 place-items-center rounded-xl bg-white text-brand-600 shadow-sm">
              <ShieldCheck :size="17" />
            </span>
            <div>
              <p class="text-[11px] font-extrabold text-ink">先试用，再决定</p>
              <p class="mt-1 text-[10px] leading-5 text-slate-500">免费版包含全部基础功能，可备份 100 个媒体文件，无需注册。</p>
            </div>
          </div>
          <a href="#download" class="mt-4 flex items-center justify-center gap-2 rounded-xl bg-white px-4 py-3 text-[11px] font-extrabold text-brand-700 shadow-sm ring-1 ring-slate-200 transition hover:ring-brand-200">
            <Download :size="13" />
            获取免费体验版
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
                  免费体验版和专业版使用同一套安装包，后续输入激活码即可升级。
                </div>

                <div v-if="faq.support" class="mt-4 grid gap-2 sm:grid-cols-2">
                  <div class="flex items-center gap-3 rounded-xl bg-emerald-50 px-3.5 py-3 ring-1 ring-emerald-100">
                    <span class="grid size-8 shrink-0 place-items-center rounded-lg bg-white text-emerald-600 shadow-sm">
                      <MessageCircle :size="14" />
                    </span>
                    <div class="min-w-0">
                      <p class="text-[8px] font-extrabold uppercase tracking-[0.12em] text-emerald-700/60">售后微信</p>
                      <p class="mt-0.5 truncate text-[10px] font-bold text-emerald-900">{{ SUPPORT_CONTACT.wechat }}</p>
                    </div>
                  </div>
                  <a :href="`mailto:${SUPPORT_CONTACT.email}`" class="flex items-center gap-3 rounded-xl bg-slate-50 px-3.5 py-3 ring-1 ring-slate-200 transition hover:ring-brand-200">
                    <span class="grid size-8 shrink-0 place-items-center rounded-lg bg-white text-brand-600 shadow-sm">
                      <Mail :size="14" />
                    </span>
                    <div class="min-w-0">
                      <p class="text-[8px] font-extrabold uppercase tracking-[0.12em] text-slate-400">售后邮箱</p>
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
