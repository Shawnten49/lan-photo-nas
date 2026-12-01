<script setup lang="ts">
import {
  ArrowRight,
  DatabaseBackup,
  FolderSearch,
  HardDrive,
  Info,
  LoaderCircle,
  ShieldCheck,
} from "lucide-vue-next";
import { computed, onMounted, ref } from "vue";
import { RouterLink } from "vue-router";
import { startLegacyScan } from "../api/admin";
import { listFamilyUsers } from "../api/auth";
import { getApiErrorMessage } from "../api/client";
import type { AdminJob, FamilyUser } from "../api/types";
import JobProgressCard from "../components/JobProgressCard.vue";
import PageHeader from "../components/PageHeader.vue";
import { useJobPolling } from "../composables/useJobPolling";
import { useToast } from "../composables/useToast";
import { useNasStore } from "../stores/nas";
import { useAuthStore } from "../stores/auth";

const store = useNasStore();
const auth = useAuthStore();
const toast = useToast();
const path = ref("");
const members = ref<FamilyUser[]>([]);
const selectedUserId = ref<number>(auth.state.user?.id ?? 0);
const starting = ref(false);
const error = ref("");
const { job, poll, polling, reset } = useJobPolling(850);

const canScan = computed(() => path.value.trim().length > 0 && !starting.value);
const isFinished = computed(
  () =>
    job.value?.status === "completed" ||
    job.value?.status === "completed_with_errors",
);

async function scan(): Promise<void> {
  const normalized = path.value.trim();
  if (!normalized) return;
  starting.value = true;
  error.value = "";
  reset();
  try {
    const created = await startLegacyScan(normalized, selectedUserId.value);
    reset(created);
    await poll(created.job_id, async (finished: AdminJob) => {
      await store.loadStats(selectedUserId.value);
      if (finished.status === "completed") {
        toast.success(
          "历史相册关联完成",
          `成功入库 ${finished.succeeded_items} 项，跳过 ${String(finished.result?.duplicates ?? 0)} 个重复文件`,
        );
      } else if (finished.status === "completed_with_errors") {
        toast.info(
          "关联完成，部分文件失败",
          `成功 ${finished.succeeded_items} 项，失败 ${finished.failed_items} 项`,
        );
      } else if (finished.status === "failed") {
        toast.error("关联扫描失败", finished.error_message ?? "请检查路径与服务状态");
      }
    });
  } catch (cause) {
    error.value = getApiErrorMessage(cause);
  } finally {
    starting.value = false;
  }
}

onMounted(async () => {
  members.value = await listFamilyUsers();
});
</script>

<template>
  <div class="mx-auto max-w-[1280px] px-4 pb-16 pt-7 sm:px-7 sm:pt-9 lg:px-10 lg:pt-12">
    <PageHeader
      eyebrow="Legacy importer"
      title="关联旧相册"
      description="为电脑本地或已注册移动硬盘中的历史目录建立索引。扫描不会移动原文件，重复 SHA256 会自动跳过。"
    >
      <RouterLink to="/gallery" class="soft-button">
        返回时光轴
        <ArrowRight :size="14" />
      </RouterLink>
    </PageHeader>

    <section class="mt-8 grid gap-4 lg:grid-cols-[minmax(0,1fr)_330px]">
      <div class="panel p-5 sm:p-7">
        <div class="flex items-start gap-3">
          <div class="grid h-11 w-11 shrink-0 place-items-center rounded-2xl bg-ink text-white">
            <FolderSearch :size="20" />
          </div>
          <div>
            <h2 class="text-lg font-bold tracking-tight">历史目录路径</h2>
            <p class="mt-1 text-xs leading-relaxed text-black/40">
              输入服务器可访问的绝对路径。外接硬盘目录必须已完成绑定。
            </p>
          </div>
        </div>

        <label class="mt-6 block text-xs font-semibold text-black/58" for="legacy-path">
          电脑 / 外接硬盘绝对路径
        </label>
        <label class="mt-4 block">
          <span class="text-xs font-semibold text-black/55">入库归属成员</span>
          <select v-model="selectedUserId" class="form-input mt-2">
            <option v-for="member in members" :key="member.id" :value="member.id">
              {{ member.display_name }} · @{{ member.username }}
            </option>
          </select>
        </label>
        <div class="mt-2 flex flex-col gap-2 sm:flex-row">
          <div class="relative min-w-0 flex-1">
            <HardDrive
              :size="16"
              class="pointer-events-none absolute left-4 top-1/2 -translate-y-1/2 text-black/25"
            />
            <input
              id="legacy-path"
              v-model="path"
              class="form-input !pl-11 font-mono !text-[12px]"
              placeholder="/Users/you/Pictures/OldLibrary"
              autocomplete="off"
              spellcheck="false"
              @keyup.enter="canScan && scan()"
            />
          </div>
          <button
            class="primary-button shrink-0 sm:min-w-36"
            :disabled="!canScan"
            @click="scan"
          >
            <LoaderCircle v-if="starting" :size="16" class="animate-spin" />
            <DatabaseBackup v-else :size="16" />
            {{ starting ? "正在启动…" : "关联扫描" }}
          </button>
        </div>

        <div class="mt-3 flex flex-wrap gap-2">
          <span class="rounded-full bg-black/[0.035] px-3 py-1.5 text-[10px] text-black/38">
          路径示例：/Users/me/Pictures/DCIM
          </span>
          <span class="rounded-full bg-black/[0.035] px-3 py-1.5 text-[10px] text-black/38">
          硬盘示例：/Volumes/MyPassport/OldAlbum 或 E:\OldAlbum
          </span>
        </div>

        <p v-if="error" class="mt-4 rounded-xl bg-red-50 px-3 py-2 text-xs text-red-600">
          {{ error }}
        </p>

        <div class="mt-6 rounded-2xl bg-[#ecece5] p-4">
          <div class="flex items-start gap-2.5">
            <Info :size="16" class="mt-0.5 shrink-0 text-black/38" />
            <p class="text-[11px] leading-relaxed text-black/48">
              电脑历史文件会通过 <span class="font-mono">data/pictures/_legacy/</span>
              下的符号链接入库，原目录保持原位；外接硬盘文件使用相对于挂载根目录的路径。
            </p>
          </div>
        </div>
      </div>

      <aside class="panel self-start bg-[#17201c] p-6 text-white">
        <p class="text-[10px] font-bold uppercase tracking-[0.18em] text-white/32">
          Safe import
        </p>
        <div class="mt-6 space-y-5">
          <div class="flex gap-3">
            <span class="grid h-7 w-7 shrink-0 place-items-center rounded-full bg-white/10 text-[10px] font-bold">1</span>
            <div>
              <p class="text-sm font-semibold">批量识别媒体</p>
              <p class="mt-1 text-[11px] leading-relaxed text-white/38">图片、HEIC 与常见视频格式分批扫描。</p>
            </div>
          </div>
          <div class="flex gap-3">
            <span class="grid h-7 w-7 shrink-0 place-items-center rounded-full bg-white/10 text-[10px] font-bold">2</span>
            <div>
              <p class="text-sm font-semibold">SHA256 去重</p>
              <p class="mt-1 text-[11px] leading-relaxed text-white/38">已在库中的内容不会再次占用空间。</p>
            </div>
          </div>
          <div class="flex gap-3">
            <span class="grid h-7 w-7 shrink-0 place-items-center rounded-full bg-white/10 text-[10px] font-bold">3</span>
            <div>
              <p class="text-sm font-semibold">本地缩略图</p>
              <p class="mt-1 text-[11px] leading-relaxed text-white/38">处理后即使硬盘离线也能浏览时间轴。</p>
            </div>
          </div>
        </div>
        <div class="mt-7 flex items-center gap-2 border-t border-white/10 pt-4 text-[10px] text-white/34">
          <ShieldCheck :size="14" />
          扫描阶段不移动任何原始文件
        </div>
      </aside>
    </section>

    <section class="mt-5">
      <JobProgressCard :job="job" :polling="polling" />
      <div v-if="!job" class="panel mt-1 flex min-h-36 items-center justify-center px-6 text-center">
        <div>
          <DatabaseBackup :size="24" class="mx-auto text-black/20" />
          <p class="mt-3 text-xs font-semibold text-black/45">任务启动后，这里会实时显示扫描、入库和重复文件统计。</p>
        </div>
      </div>
      <div v-if="isFinished" class="mt-4 flex justify-end">
        <RouterLink to="/gallery" class="primary-button">
          在时光轴查看
          <ArrowRight :size="15" />
        </RouterLink>
      </div>
    </section>
  </div>
</template>

