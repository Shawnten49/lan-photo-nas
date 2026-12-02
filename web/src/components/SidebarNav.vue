<script setup lang="ts">
import {
  DatabaseBackup,
  FolderCog,
  HardDrive,
  Images,
  LayoutDashboard,
  LogOut,
  ScanFace,
  Smartphone,
  Users,
} from "lucide-vue-next";
import { computed, onMounted, ref } from "vue";
import { RouterLink, useRoute, useRouter } from "vue-router";
import { useI18n } from "vue-i18n";
import PhoneConnectionModal from "./PhoneConnectionModal.vue";
import LanguageSwitch from "./LanguageSwitch.vue";
import LicenseStatusBadge from "./LicenseStatusBadge.vue";
import { useNasStore } from "../stores/nas";
import { useAuthStore } from "../stores/auth";
import { useSystemStore } from "../stores/system";

const route = useRoute();
const router = useRouter();
const { t } = useI18n();
const store = useNasStore();
const auth = useAuthStore();
const system = useSystemStore();
const phoneConnectionOpen = ref(false);
const onlineCount = computed(
  () => store.state.disks.filter((disk) => disk.is_online).length,
);
function isNavActive(path: string): boolean {
  return route.path === path || route.path.startsWith(`${path}/`);
}

const navItems = computed(() => [
  { to: "/dashboard", label: t("nav.dashboard"), icon: LayoutDashboard },
  { to: "/gallery", label: t("nav.timeline"), icon: Images },
  ...(system.state.capabilities.face_recognition
    ? [{ to: "/people", label: t("nav.people"), icon: ScanFace }]
    : []),
  { to: "/rules", label: t("nav.rules"), icon: FolderCog },
  { to: "/legacy", label: t("nav.legacy"), icon: DatabaseBackup },
  ...(auth.state.user?.is_admin
    ? [{ to: "/members", label: t("nav.members"), icon: Users }]
    : []),
]);

function logout(): void {
  auth.logout();
  void router.replace("/login");
}

onMounted(() => {
  const url = new URL(window.location.href);
  if (url.searchParams.get("connect") !== "phone") return;
  phoneConnectionOpen.value = true;
  url.searchParams.delete("connect");
  window.history.replaceState({}, "", `${url.pathname}${url.search}${url.hash}`);
});
</script>

<template>
  <aside
    class="fixed inset-y-0 left-0 z-40 hidden w-[248px] flex-col bg-[#17201c] px-4 pb-5 pt-7 text-white lg:flex"
  >
    <div class="flex items-center gap-3 px-3">
      <div
        class="grid h-10 w-10 place-items-center rounded-2xl bg-[#cfe6d4] text-[#183326] shadow-inner"
      >
        <HardDrive :size="20" :stroke-width="2.1" />
      </div>
      <div>
        <p class="text-[15px] font-bold tracking-tight">LanPhotoNAS</p>
        <p class="text-[10px] uppercase tracking-[0.19em] text-white/38">
          {{ t("app.tagline") }}
        </p>
      </div>
      <button
        class="ml-auto grid h-9 w-9 place-items-center rounded-xl text-white/42 transition hover:bg-white/10 hover:text-white"
        :title="t('nav.connectPhone')"
        :aria-label="t('nav.connectPhone')"
        @click="phoneConnectionOpen = true"
      >
        <Smartphone :size="17" />
      </button>
    </div>
    <div class="mt-4 px-1">
      <LicenseStatusBadge class="w-full justify-center" />
    </div>
    <div class="mt-2 px-1">
      <LanguageSwitch class="w-full justify-center" />
    </div>

    <nav class="mt-10 space-y-1.5">
      <RouterLink
        v-for="item in navItems"
        :key="item.to"
        :to="item.to"
        class="group flex items-center gap-3 rounded-2xl px-3.5 py-3 text-sm font-medium text-white/48 transition hover:bg-white/[0.065] hover:text-white"
        :class="{ '!bg-white/[0.095] !text-white': isNavActive(item.to) }"
      >
        <component
          :is="item.icon"
          :size="18"
          :stroke-width="isNavActive(item.to) ? 2.2 : 1.8"
        />
        <span>{{ item.label }}</span>
        <span
          v-if="isNavActive(item.to)"
          class="ml-auto h-1.5 w-1.5 rounded-full bg-[#a8d3b5]"
        />
      </RouterLink>
    </nav>

    <div class="mt-auto rounded-[24px] border border-white/[0.07] bg-white/[0.045] p-4">
      <div class="flex items-center gap-3">
        <span class="grid h-9 w-9 place-items-center rounded-xl bg-white/10 text-xs font-bold text-white">
          {{ auth.state.user?.display_name?.slice(0, 1) }}
        </span>
        <div class="min-w-0 flex-1">
          <p class="truncate text-xs font-semibold text-white/86">{{ auth.state.user?.display_name }}</p>
          <p class="mt-0.5 truncate font-mono text-[9px] text-white/32">@{{ auth.state.user?.username }}</p>
        </div>
        <button class="rounded-lg p-1.5 text-white/35 hover:bg-white/10 hover:text-white" :aria-label="t('nav.switchAccount')" @click="logout">
          <LogOut :size="15" />
        </button>
      </div>
      <div class="flex items-center justify-between">
        <span class="text-[10px] font-semibold uppercase tracking-[0.15em] text-white/34">
          {{ t("common.storage") }}
        </span>
        <span class="flex items-center gap-1.5 text-[11px] text-white/52">
          <span
            class="h-1.5 w-1.5 rounded-full"
            :class="onlineCount ? 'bg-emerald-400' : 'bg-red-400'"
          />
          {{ onlineCount }}/{{ store.state.disks.length }} {{ t("common.online") }}
        </span>
      </div>
      <p class="mt-4 text-[13px] font-semibold text-white/84">
        {{ t("app.tagline") }}
      </p>
      <p class="mt-1 text-[11px] leading-relaxed text-white/35">
        {{ t("gallery.timelineDescription") }}
      </p>
    </div>
  </aside>

  <header
    class="sticky top-0 z-30 border-b border-black/[0.055] bg-canvas/90 px-4 py-3 backdrop-blur-xl lg:hidden"
  >
    <div class="mx-auto max-w-3xl">
      <div class="flex items-center justify-between gap-2">
        <RouterLink to="/dashboard" class="flex min-w-0 items-center gap-2.5">
          <div class="grid h-9 w-9 shrink-0 place-items-center rounded-xl bg-ink text-white">
            <HardDrive :size="17" />
          </div>
          <span class="hidden truncate text-sm font-bold sm:inline">LanPhotoNAS</span>
        </RouterLink>
        <div class="flex min-w-0 items-center justify-end gap-1">
          <LanguageSwitch compact />
          <LicenseStatusBadge compact />
          <button
            class="grid h-9 w-9 shrink-0 place-items-center rounded-full bg-white text-black/38 shadow-sm"
            :title="t('nav.connectPhone')"
            :aria-label="t('nav.connectPhone')"
            @click="phoneConnectionOpen = true"
          >
            <Smartphone :size="16" />
          </button>
          <button class="grid h-9 w-9 shrink-0 place-items-center rounded-full bg-white text-black/38 shadow-sm" :aria-label="t('nav.switchAccount')" @click="logout">
            <LogOut :size="16" />
          </button>
        </div>
      </div>
      <div class="mt-2 flex w-full items-center gap-1 overflow-x-auto rounded-full bg-white p-1 shadow-sm">
        <RouterLink
          v-for="item in navItems"
          :key="item.to"
          :to="item.to"
          :aria-label="item.label"
          class="grid h-9 w-9 shrink-0 place-items-center rounded-full text-black/38 transition"
          :class="{ 'bg-ink text-white': isNavActive(item.to) }"
        >
          <component :is="item.icon" :size="17" />
        </RouterLink>
      </div>
    </div>
  </header>

  <PhoneConnectionModal
    :open="phoneConnectionOpen"
    @close="phoneConnectionOpen = false"
  />
</template>

