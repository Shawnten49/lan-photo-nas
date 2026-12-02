<script setup lang="ts">
import {
  CalendarRange,
  FolderCog,
  LoaderCircle,
  Plus,
  RefreshCw,
  Sparkles,
} from "lucide-vue-next";
import { onMounted, reactive, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { listFamilyUsers } from "../api/auth";
import { getApiErrorMessage } from "../api/client";
import { createArchiveRule, getArchiveRules } from "../api/rules";
import type { ArchiveRule, FamilyUser } from "../api/types";
import PageHeader from "../components/PageHeader.vue";
import { useToast } from "../composables/useToast";
import { useAuthStore } from "../stores/auth";
import { formatDate } from "../utils/format";

const toast = useToast();
const { t } = useI18n();
const auth = useAuthStore();
const rules = ref<ArchiveRule[]>([]);
const members = ref<FamilyUser[]>([]);
const selectedRuleUserId = ref<number | null>(auth.state.user?.id ?? null);
const loading = ref(false);
const saving = ref(false);
const error = ref("");
const form = reactive({
  folderName: "",
  startDate: new Date().toISOString().slice(0, 10),
  endDate: new Date().toISOString().slice(0, 10),
  applyImmediately: true,
});

function suggestedFolderName(): void {
  const yyyymmdd = form.startDate.replaceAll("-", "");
  const eventName = form.folderName.includes("-")
    ? form.folderName.split("-").slice(1).join("-")
    : t("rules.defaultEvent");
  form.folderName = `${yyyymmdd}-${eventName || t("rules.defaultEvent")}`;
}

async function loadRules(): Promise<void> {
  loading.value = true;
  error.value = "";
  try {
    rules.value = await getArchiveRules(
      auth.state.user?.is_admin ? selectedRuleUserId.value ?? undefined : undefined,
    );
  } catch (cause) {
    error.value = getApiErrorMessage(cause);
  } finally {
    loading.value = false;
  }
}

async function submit(): Promise<void> {
  if (!form.folderName.trim()) {
    error.value = t("rules.invalidFolder");
    return;
  }
  saving.value = true;
  error.value = "";
  try {
    const rule = await createArchiveRule({
      folder_name: form.folderName.trim(),
      start_date: form.startDate,
      end_date: form.endDate || form.startDate,
      apply_immediately: form.applyImmediately,
      ...(auth.state.user?.is_admin && selectedRuleUserId.value
        ? { user_id: selectedRuleUserId.value }
        : {}),
    });
    toast.success(
      t("rules.created"),
      form.applyImmediately
        ? t("rules.createdTriggered")
        : t("rules.createdFuture", { folder: rule.folder_name }),
    );
    await loadRules();
  } catch (cause) {
    error.value = getApiErrorMessage(cause);
  } finally {
    saving.value = false;
  }
}

function memberName(userId: number): string {
  return members.value.find((member) => member.id === userId)?.display_name
    ?? t("rules.memberFallback", { id: userId });
}

watch(selectedRuleUserId, () => {
  void loadRules();
});

onMounted(async () => {
  if (auth.state.user?.is_admin) {
    members.value = await listFamilyUsers();
  }
  await loadRules();
});
</script>

<template>
  <div class="mx-auto max-w-[1320px] px-4 pb-16 pt-7 sm:px-7 sm:pt-9 lg:px-10 lg:pt-12">
    <PageHeader
      :eyebrow="t('rules.eyebrow')"
      :title="t('rules.title')"
      :description="t('rules.description')"
    >
      <button class="soft-button" :disabled="loading" @click="loadRules">
        <RefreshCw :size="15" :class="{ 'animate-spin': loading }" />
        {{ t("rules.refresh") }}
      </button>
    </PageHeader>

    <section class="mt-8 grid gap-4 xl:grid-cols-[440px_minmax(0,1fr)]">
      <form class="panel p-5 sm:p-6" @submit.prevent="submit">
        <div class="flex items-center gap-3">
          <div class="grid h-10 w-10 place-items-center rounded-2xl bg-ink text-white">
            <FolderCog :size="19" />
          </div>
          <div>
            <h2 class="text-lg font-bold">{{ t("rules.create") }}</h2>
            <p class="text-xs text-black/40">{{ t("rules.folderHint") }}</p>
          </div>
        </div>

        <div class="mt-6 grid grid-cols-2 gap-3">
          <label class="block">
            <span class="text-xs font-semibold text-black/55">{{ t("rules.startDate") }}</span>
            <input v-model="form.startDate" type="date" class="form-input mt-2" required />
          </label>
          <label class="block">
            <span class="text-xs font-semibold text-black/55">{{ t("rules.endDate") }}</span>
            <input v-model="form.endDate" type="date" class="form-input mt-2" required />
          </label>
        </div>

        <label v-if="auth.state.user?.is_admin" class="mt-4 block">
          <span class="text-xs font-semibold text-black/55">{{ t("rules.owner") }}</span>
          <select v-model="selectedRuleUserId" class="form-input mt-2">
            <option v-for="member in members" :key="member.id" :value="member.id">
              {{ member.display_name }} · @{{ member.username }}
            </option>
          </select>
        </label>

        <label class="mt-4 block">
          <span class="flex items-center justify-between text-xs font-semibold text-black/55">
            {{ t("rules.folderName") }}
            <button
              type="button"
              class="inline-flex items-center gap-1 text-moss-700"
              @click="suggestedFolderName"
            >
              <Sparkles :size="12" />
              {{ t("rules.autoDate") }}
            </button>
          </span>
          <input
            v-model="form.folderName"
            class="form-input mt-2 font-mono !text-[12px]"
            :placeholder="t('rules.folderPlaceholder')"
            maxlength="255"
            required
          />
        </label>

        <label class="mt-4 flex cursor-pointer items-start gap-3 rounded-2xl bg-[#eeeee8] p-3.5">
          <input
            v-model="form.applyImmediately"
            type="checkbox"
            class="mt-0.5 h-4 w-4 rounded border-black/20 accent-moss-600"
          />
          <span>
            <span class="block text-xs font-semibold">{{ t("rules.applyNow") }}</span>
            <span class="mt-1 block text-[10px] leading-relaxed text-black/40">
              {{ t("rules.applyHint") }}
            </span>
          </span>
        </label>

        <p v-if="error" class="mt-4 rounded-xl bg-red-50 px-3 py-2 text-xs text-red-600">
          {{ error }}
        </p>

        <button class="primary-button mt-5 w-full" :disabled="saving" type="submit">
          <LoaderCircle v-if="saving" :size="16" class="animate-spin" />
          <Plus v-else :size="16" />
          {{ saving ? t("rules.creating") : t("rules.createAction") }}
        </button>
      </form>

      <section class="panel overflow-hidden">
        <div class="flex items-center justify-between border-b border-black/[0.06] px-5 py-4">
          <div>
            <h2 class="text-sm font-bold">{{ t("rules.existing") }}</h2>
            <p class="mt-0.5 text-xs text-black/38">{{ t("rules.overlapHint") }}</p>
          </div>
          <span class="rounded-full bg-black/[0.04] px-3 py-1.5 text-[10px] font-bold text-black/40">
            {{ t("rules.count", { count: rules.length }) }}
          </span>
        </div>

        <div v-if="loading" class="grid min-h-48 place-items-center">
          <LoaderCircle :size="22" class="animate-spin text-moss-600" />
        </div>
        <div v-else-if="rules.length" class="divide-y divide-black/[0.055]">
          <article v-for="rule in rules" :key="rule.id" class="flex items-center gap-4 px-5 py-4">
            <div class="grid h-10 w-10 shrink-0 place-items-center rounded-xl bg-moss-50 text-moss-700">
              <CalendarRange :size="18" />
            </div>
            <div class="min-w-0 flex-1">
              <p class="truncate font-mono text-[12px] font-semibold">{{ rule.folder_name }}</p>
              <p class="mt-1 text-[10px] text-black/38">
                {{ memberName(rule.user_id) }}
                ·
                {{ rule.start_date }} → {{ rule.end_date }}
                · {{ t("rules.createdAt", { date: formatDate(rule.created_at, true) }) }}
              </p>
            </div>
          </article>
        </div>
        <div v-else class="grid min-h-48 place-items-center text-center text-sm text-black/35">
          {{ t("rules.empty") }}
        </div>
      </section>
    </section>
  </div>
</template>

