<script setup lang="ts">
import {
  Check,
  Copy,
  LoaderCircle,
  RefreshCw,
  Smartphone,
  Wifi,
  X,
} from "lucide-vue-next";
import QrcodeVue from "qrcode.vue";
import { computed, ref, watch } from "vue";
import { getApiErrorMessage } from "../api/client";
import { getNetworkInfo } from "../api/system";
import type { NetworkInfo } from "../api/types";

const props = defineProps<{
  open: boolean;
}>();

const emit = defineEmits<{
  close: [];
}>();

const info = ref<NetworkInfo | null>(null);
const selectedIp = ref("");
const loading = ref(false);
const error = ref("");
const copied = ref(false);

const qrPayload = computed(() => {
  if (!selectedIp.value || !info.value) return "";
  return JSON.stringify({
    protocol: "lanphoto",
    ip: selectedIp.value,
    port: info.value.port,
    name: info.value.device_name,
  });
});

const endpointLabel = computed(() =>
  selectedIp.value && info.value
    ? `${selectedIp.value}:${info.value.port}`
    : "未获取到可用地址",
);
const isWindows = computed(() => info.value?.os_type === "windows");

async function loadInfo(): Promise<void> {
  loading.value = true;
  error.value = "";
  copied.value = false;
  try {
    const response = await getNetworkInfo();
    info.value = response;
    selectedIp.value = response.ips[0] ?? "";
  } catch (cause) {
    error.value = getApiErrorMessage(cause);
  } finally {
    loading.value = false;
  }
}

async function copyEndpoint(): Promise<void> {
  if (!endpointLabel.value || !selectedIp.value) return;
  try {
    await navigator.clipboard.writeText(endpointLabel.value);
    copied.value = true;
    window.setTimeout(() => {
      copied.value = false;
    }, 1_500);
  } catch {
    error.value = "复制失败，请手动记录地址";
  }
}

watch(
  () => props.open,
  (open) => {
    if (open) void loadInfo();
  },
);
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div
        v-if="open"
        class="fixed inset-0 z-[78] grid place-items-center overflow-y-auto bg-ink/48 p-4 backdrop-blur-sm"
        @click.self="emit('close')"
      >
        <section class="w-full max-w-xl overflow-hidden rounded-[30px] bg-[#f8f9f5] shadow-float">
          <header class="flex items-start justify-between border-b border-black/[0.06] p-6">
            <div class="flex gap-3.5">
              <div class="grid h-11 w-11 place-items-center rounded-2xl bg-ink text-white">
                <Smartphone :size="21" />
              </div>
              <div>
                <h2 class="text-xl font-bold tracking-tight">连接手机 App</h2>
                <p class="mt-1 text-xs text-black/42">
                  选择电脑当前网卡的局域网地址，再使用 Android App 扫码绑定。
                </p>
              </div>
            </div>
            <button
              class="rounded-full p-2 text-black/35 hover:bg-black/5"
              aria-label="关闭"
              @click="emit('close')"
            >
              <X :size="18" />
            </button>
          </header>

          <div class="p-6">
            <div v-if="loading" class="grid min-h-72 place-items-center">
              <div class="text-center">
                <LoaderCircle :size="26" class="mx-auto animate-spin text-moss-600" />
                <p class="mt-3 text-xs text-black/38">正在读取电脑局域网地址…</p>
              </div>
            </div>

            <template v-else-if="info">
              <label v-if="info.ips.length" class="block">
                <span class="flex items-center gap-2 text-xs font-semibold text-black/54">
                  <Wifi :size="14" />
                  局域网网卡
                </span>
                <select v-model="selectedIp" class="form-input mt-2 font-mono !text-[12px]">
                  <option v-for="ip in info.ips" :key="ip" :value="ip">{{ ip }}</option>
                </select>
              </label>

              <div v-if="qrPayload" class="mt-5 rounded-[26px] bg-white p-5 shadow-sm">
                <div class="mx-auto w-fit rounded-2xl border border-black/[0.06] bg-white p-3">
                  <QrcodeVue
                    :value="qrPayload"
                    :size="220"
                    level="M"
                    render-as="svg"
                  />
                </div>
                <div class="mt-4 text-center">
                  <p class="font-mono text-lg font-bold tracking-tight">{{ endpointLabel }}</p>
                  <p class="mt-1 text-[11px] text-black/36">
                    {{ info.device_name }} · 使用 LanPhotoNAS Android App 扫码
                  </p>
                  <p class="mt-1 break-all text-[10px] text-black/30">
                    数据目录：<span class="font-mono">{{ info.default_storage_path }}</span>
                  </p>
                </div>
                <button
                  class="mx-auto mt-3 inline-flex items-center gap-1.5 text-[11px] font-semibold text-moss-700"
                  @click="copyEndpoint"
                >
                  <Check v-if="copied" :size="13" />
                  <Copy v-else :size="13" />
                  {{ copied ? "已复制" : "复制 IP:端口" }}
                </button>
                <p
                  v-if="isWindows"
                  class="mt-4 rounded-xl bg-sky-50 px-3 py-2 text-[10px] leading-relaxed text-sky-800"
                >
                  提示：若手机无法扫码连接，请在 Windows 防火墙弹窗中勾选允许“专用网络”访问
                </p>
              </div>

              <div v-else class="mt-5 rounded-2xl border border-dashed border-black/10 bg-white p-8 text-center">
                <Wifi :size="26" class="mx-auto text-black/22" />
                <p class="mt-3 text-sm font-semibold">没有检测到活跃的局域网 IPv4 地址</p>
                <p class="mt-1 text-xs leading-relaxed text-black/36">
                  请连接 Wi-Fi、手机热点或局域网，然后刷新；VPN/utun 与 Docker 虚拟网卡不会用于二维码。
                </p>
              </div>

              <p v-if="error" class="mt-4 rounded-xl bg-red-50 px-3 py-2 text-xs text-red-600">
                {{ error }}
              </p>

              <div class="mt-5 flex justify-end gap-2">
                <button class="soft-button" @click="loadInfo">
                  <RefreshCw :size="14" />
                  刷新地址
                </button>
                <button class="primary-button" @click="emit('close')">完成</button>
              </div>
            </template>

            <div v-else class="rounded-2xl bg-red-50 p-4 text-sm text-red-600">
              {{ error || "无法读取网络信息" }}
            </div>
          </div>
        </section>
      </div>
    </Transition>
  </Teleport>
</template>
