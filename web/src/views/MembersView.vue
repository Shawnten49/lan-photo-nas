<script setup lang="ts">
import { KeyRound, LoaderCircle, Plus, RefreshCw, ShieldCheck, UserPlus, Users } from "lucide-vue-next";
import { onMounted, reactive, ref } from "vue";
import {
  createFamilyUser,
  listFamilyUsers,
  resetFamilyPassword,
} from "../api/auth";
import { getApiErrorMessage } from "../api/client";
import type { FamilyUser } from "../api/types";
import PageHeader from "../components/PageHeader.vue";
import { useToast } from "../composables/useToast";
import { useAuthStore } from "../stores/auth";

const auth = useAuthStore();
const toast = useToast();
const users = ref<FamilyUser[]>([]);
const loading = ref(false);
const saving = ref(false);
const error = ref("");
const resetUserId = ref<number | null>(null);
const resetPin = ref("");
const form = reactive({
  username: "",
  displayName: "",
  pin: "",
});

function avatarText(user: FamilyUser): string {
  return (user.display_name || user.username).trim().slice(0, 1).toUpperCase();
}

async function loadUsers(): Promise<void> {
  loading.value = true;
  error.value = "";
  try {
    users.value = await listFamilyUsers();
  } catch (cause) {
    error.value = getApiErrorMessage(cause);
  } finally {
    loading.value = false;
  }
}

async function createUser(): Promise<void> {
  saving.value = true;
  error.value = "";
  try {
    await createFamilyUser({
      username: form.username.trim(),
      display_name: form.displayName.trim(),
      password: form.pin,
    });
    toast.success("家庭成员已创建", `${form.displayName} 现在可以登录手机端。`);
    form.username = "";
    form.displayName = "";
    form.pin = "";
    await loadUsers();
  } catch (cause) {
    error.value = getApiErrorMessage(cause);
  } finally {
    saving.value = false;
  }
}

function startReset(user: FamilyUser): void {
  resetUserId.value = user.id;
  resetPin.value = "";
}

async function resetPassword(): Promise<void> {
  if (!resetUserId.value || resetPin.value.length < 4) return;
  saving.value = true;
  error.value = "";
  try {
    await resetFamilyPassword(resetUserId.value, resetPin.value);
    toast.success("PIN 已重置", "该成员可使用新 PIN 重新登录。");
    resetUserId.value = null;
    resetPin.value = "";
  } catch (cause) {
    error.value = getApiErrorMessage(cause);
  } finally {
    saving.value = false;
  }
}

onMounted(loadUsers);
</script>

<template>
  <div class="mx-auto max-w-[1320px] px-4 pb-16 pt-7 sm:px-7 sm:pt-9 lg:px-10 lg:pt-12">
    <PageHeader
      eyebrow="Family access"
      title="家庭成员"
      description="成员英文标识会同时用于 Mac 热存储和移动硬盘目录。跨成员共享原图但各自拥有独立索引。"
    >
      <button class="soft-button" :disabled="loading" @click="loadUsers">
        <RefreshCw :size="15" :class="{ 'animate-spin': loading }" />
        刷新成员
      </button>
    </PageHeader>

    <div v-if="!auth.state.user?.is_admin" class="panel mt-8 p-8 text-center">
      <ShieldCheck :size="30" class="mx-auto text-black/20" />
      <p class="mt-4 text-sm font-semibold">仅管理员可以维护家庭成员</p>
    </div>

    <template v-else>
      <section class="mt-8 grid gap-4 xl:grid-cols-[420px_minmax(0,1fr)]">
        <form class="panel p-5 sm:p-6" @submit.prevent="createUser">
          <div class="flex items-center gap-3">
            <div class="grid h-10 w-10 place-items-center rounded-2xl bg-ink text-white">
              <UserPlus :size="19" />
            </div>
            <div>
              <h2 class="text-lg font-bold">新建成员</h2>
              <p class="mt-1 text-xs text-black/38">英文标识创建后不建议修改</p>
            </div>
          </div>

          <label class="mt-6 block">
            <span class="text-xs font-semibold text-black/55">英文标识</span>
            <input
              v-model="form.username"
              class="form-input mt-2 font-mono"
              pattern="[A-Za-z0-9_-]{2,32}"
              placeholder="wife"
              maxlength="32"
              required
            />
          </label>
          <label class="mt-4 block">
            <span class="text-xs font-semibold text-black/55">显示昵称</span>
            <input
              v-model="form.displayName"
              class="form-input mt-2"
              placeholder="老婆"
              maxlength="128"
              required
            />
          </label>
          <label class="mt-4 block">
            <span class="text-xs font-semibold text-black/55">初始 PIN</span>
            <input
              v-model="form.pin"
              class="form-input mt-2 tracking-[0.2em]"
              type="password"
              inputmode="numeric"
              minlength="4"
              maxlength="64"
              placeholder="至少 4 位"
              required
            />
          </label>

          <p v-if="error" class="mt-4 rounded-xl bg-red-50 px-3 py-2 text-xs text-red-600">
            {{ error }}
          </p>
          <button class="primary-button mt-5 w-full" :disabled="saving" type="submit">
            <LoaderCircle v-if="saving" :size="16" class="animate-spin" />
            <Plus v-else :size="16" />
            创建家庭成员
          </button>
        </form>

        <section class="panel overflow-hidden">
          <div class="flex items-center justify-between border-b border-black/[0.06] px-5 py-4">
            <div>
              <h2 class="text-sm font-bold">成员列表</h2>
              <p class="mt-0.5 text-xs text-black/38">每个成员拥有独立时间轴与归档规则</p>
            </div>
            <span class="rounded-full bg-black/[0.04] px-3 py-1.5 text-[10px] font-bold text-black/40">
              {{ users.length }} 人
            </span>
          </div>

          <div v-if="loading" class="grid min-h-48 place-items-center">
            <LoaderCircle :size="22" class="animate-spin text-moss-600" />
          </div>
          <div v-else-if="users.length" class="divide-y divide-black/[0.055]">
            <article v-for="user in users" :key="user.id" class="flex flex-wrap items-center gap-4 px-5 py-4">
              <div class="grid h-11 w-11 shrink-0 place-items-center rounded-2xl bg-[#e4eadf] text-sm font-bold text-[#294431]">
                {{ avatarText(user) }}
              </div>
              <div class="min-w-0 flex-1">
                <p class="truncate text-sm font-bold">{{ user.display_name }}</p>
                <p class="mt-1 font-mono text-[10px] text-black/36">@{{ user.username }}</p>
              </div>
              <span
                v-if="user.id === auth.state.user.id"
                class="rounded-full bg-moss-50 px-2.5 py-1 text-[9px] font-bold text-moss-700"
              >
                当前账号
              </span>
              <button class="soft-button !px-3 !py-2" @click="startReset(user)">
                <KeyRound :size="14" />
                重置 PIN
              </button>
            </article>
          </div>
          <div v-else class="grid min-h-48 place-items-center text-center">
            <div>
              <Users :size="28" class="mx-auto text-black/20" />
              <p class="mt-3 text-sm text-black/38">暂无家庭成员</p>
            </div>
          </div>
        </section>
      </section>

      <div
        v-if="resetUserId"
        class="fixed inset-0 z-[72] grid place-items-center bg-ink/45 p-4 backdrop-blur-sm"
        @click.self="resetUserId = null"
      >
        <form class="w-full max-w-sm rounded-[28px] bg-[#f8f9f5] p-6 shadow-float" @submit.prevent="resetPassword">
          <h2 class="text-xl font-bold">重置成员 PIN</h2>
          <p class="mt-1 text-xs text-black/40">旧 Token 仍保持有效，仅更新后续登录凭据。</p>
          <input
            v-model="resetPin"
            class="form-input mt-5 tracking-[0.2em]"
            type="password"
            inputmode="numeric"
            minlength="4"
            maxlength="64"
            placeholder="输入新 PIN"
            autofocus
            required
          />
          <div class="mt-5 flex justify-end gap-2">
            <button type="button" class="soft-button" @click="resetUserId = null">取消</button>
            <button type="submit" class="primary-button" :disabled="saving || resetPin.length < 4">
              <LoaderCircle v-if="saving" :size="15" class="animate-spin" />
              确认重置
            </button>
          </div>
        </form>
      </div>
    </template>
  </div>
</template>
