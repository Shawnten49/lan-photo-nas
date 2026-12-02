<script setup lang="ts">
import { KeyRound, LoaderCircle, RefreshCw, ShieldCheck, Users } from "lucide-vue-next";
import { computed, onMounted, ref } from "vue";
import { useRouter } from "vue-router";
import { useI18n } from "vue-i18n";
import { listFamilyUsers } from "../api/auth";
import { getApiErrorMessage } from "../api/client";
import type { FamilyUser } from "../api/types";
import { useAuthStore } from "../stores/auth";

const router = useRouter();
const { t } = useI18n();
const auth = useAuthStore();
const users = ref<FamilyUser[]>([]);
const selected = ref<FamilyUser | null>(null);
const pin = ref("");
const loading = ref(false);
const error = ref("");
const canLogin = computed(
  () => Boolean(selected.value && pin.value.length >= 4 && !auth.state.loginBusy),
);

function avatarText(user: FamilyUser): string {
  return (user.display_name || user.username).trim().slice(0, 1).toUpperCase();
}

async function loadUsers(): Promise<void> {
  loading.value = true;
  error.value = "";
  try {
    users.value = await listFamilyUsers();
    if (
      selected.value &&
      !users.value.some((user) => user.id === selected.value?.id)
    ) {
      selected.value = null;
    }
  } catch (cause) {
    error.value = getApiErrorMessage(cause);
  } finally {
    loading.value = false;
  }
}

async function submit(): Promise<void> {
  if (!canLogin.value || !selected.value) return;
  error.value = "";
  try {
    await auth.login(selected.value.username, pin.value);
    await router.replace("/dashboard");
  } catch (cause) {
    error.value = getApiErrorMessage(cause);
  }
}

onMounted(loadUsers);
</script>

<template>
  <main class="relative grid min-h-screen place-items-center overflow-hidden bg-[#f3f4ef] px-4 py-10">
    <div class="pointer-events-none absolute -left-36 -top-40 h-[520px] w-[520px] rounded-full bg-moss-200/45 blur-3xl" />
    <div class="pointer-events-none absolute -bottom-52 -right-32 h-[560px] w-[560px] rounded-full bg-[#dac9a7]/45 blur-3xl" />

    <section class="relative w-full max-w-2xl overflow-hidden rounded-[34px] border border-white/80 bg-white/88 p-6 shadow-float backdrop-blur-xl sm:p-9">
      <div class="flex items-start justify-between gap-4">
        <div>
          <p class="text-[10px] font-bold uppercase tracking-[0.2em] text-moss-600">{{ t("app.tagline") }}</p>
          <h1 class="mt-3 text-3xl font-bold tracking-[-0.045em] sm:text-4xl">{{ t("auth.title") }}</h1>
          <p class="mt-2 text-xs leading-relaxed text-black/42">
            {{ t("auth.subtitle") }}
          </p>
        </div>
        <div class="grid h-12 w-12 shrink-0 place-items-center rounded-2xl bg-ink text-white">
          <ShieldCheck :size="23" />
        </div>
      </div>

      <div v-if="loading" class="grid min-h-48 place-items-center">
        <LoaderCircle :size="25" class="animate-spin text-moss-600" />
      </div>
      <div v-else-if="users.length" class="mt-7 grid grid-cols-2 gap-3 sm:grid-cols-3">
        <button
          v-for="user in users"
          :key="user.id"
          class="rounded-[22px] border p-4 text-left transition"
          :class="
            selected?.id === user.id
              ? 'border-moss-500 bg-moss-50 shadow-sm'
              : 'border-black/[0.07] bg-white hover:-translate-y-0.5 hover:border-moss-300'
          "
          @click="selected = user"
        >
          <span class="grid h-12 w-12 place-items-center rounded-2xl bg-ink text-lg font-bold text-white">
            {{ avatarText(user) }}
          </span>
          <span class="mt-3 block truncate text-sm font-bold">{{ user.display_name }}</span>
          <span class="mt-1 block truncate font-mono text-[10px] text-black/35">@{{ user.username }}</span>
        </button>
      </div>
      <div v-else class="mt-7 rounded-[22px] border border-dashed border-black/10 p-8 text-center">
        <Users :size="28" class="mx-auto text-black/20" />
        <p class="mt-3 text-sm font-semibold">{{ t("auth.noMembers") }}</p>
        <p class="mt-1 text-xs text-black/36">{{ t("auth.checkService") }}</p>
      </div>

      <form class="mt-7" @submit.prevent="submit">
        <label class="text-xs font-semibold text-black/58" for="login-pin">
          {{ selected ? t("auth.enterPin", { name: selected.display_name }) : t("auth.selectMember") }}
        </label>
        <div class="mt-2 flex gap-2">
          <div class="relative min-w-0 flex-1">
            <KeyRound
              :size="16"
              class="pointer-events-none absolute left-4 top-1/2 -translate-y-1/2 text-black/24"
            />
            <input
              id="login-pin"
              v-model="pin"
              class="form-input !pl-11 tracking-[0.25em]"
              type="password"
              inputmode="numeric"
              autocomplete="current-password"
              maxlength="64"
          :placeholder="t('auth.pinPlaceholder')"
              :disabled="!selected"
            />
          </div>
          <button class="primary-button min-w-28" :disabled="!canLogin" type="submit">
            <LoaderCircle v-if="auth.state.loginBusy" :size="16" class="animate-spin" />
            <KeyRound v-else :size="16" />
          {{ t("auth.login") }}
          </button>
        </div>
      </form>

      <div class="mt-4 flex items-start justify-between gap-3">
        <p v-if="error || auth.state.error" class="flex-1 rounded-xl bg-red-50 px-3 py-2 text-xs text-red-600">
          {{ error || auth.state.error }}
        </p>
        <button class="ml-auto inline-flex items-center gap-1.5 py-2 text-[11px] font-semibold text-black/38 hover:text-ink" @click="loadUsers">
          <RefreshCw :size="13" />
        {{ t("auth.reload") }}
        </button>
      </div>
    </section>
  </main>
</template>
