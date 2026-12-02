<script setup lang="ts">
import { onBeforeUnmount, watch } from "vue";
import { RouterView, useRouter } from "vue-router";
import LicenseModal from "./components/LicenseModal.vue";
import SidebarNav from "./components/SidebarNav.vue";
import ToastHost from "./components/ToastHost.vue";
import {
  applyDocumentLocale,
  i18n,
} from "./i18n";
import { useAuthStore } from "./stores/auth";
import { useLicenseStore } from "./stores/license";
import { useSystemStore } from "./stores/system";

const router = useRouter();
const auth = useAuthStore();
const authenticated = auth.isAuthenticated;
const license = useLicenseStore();
const system = useSystemStore();

function onUnauthorized(): void {
  auth.restoreSession();
  void router.replace("/login");
}

function onLicenseRequired(event: Event): void {
  const detail = (event as CustomEvent<{ message?: string }>).detail;
  license.openModal(detail?.message ?? "");
  void license.loadStatus();
}

watch(
  authenticated,
  (isAuthenticated) => {
    if (isAuthenticated) {
      void license.loadStatus();
      void system.loadCapabilities();
    } else {
      license.reset();
      system.reset();
    }
  },
  { immediate: true },
);

watch(
  [
    () => system.state.loaded,
    () => system.state.capabilities.face_recognition,
  ],
  ([loaded, enabled]) => {
    if (
      loaded &&
      !enabled &&
      router.currentRoute.value.path.startsWith("/people")
    ) {
      void router.replace("/dashboard");
    }
  },
);

watch(i18n.global.locale, () => {
  applyDocumentLocale();
  const titleKey = String(
    router.currentRoute.value.meta.titleKey ?? "nav.dashboard",
  );
  document.title = `${i18n.global.t(titleKey)} · LanPhotoNAS`;
});

// Register before child views mount so their first API call can never race
// ahead of the global 401/402 handling.
window.addEventListener("lanphoto:unauthorized", onUnauthorized);
window.addEventListener("lanphoto:license-required", onLicenseRequired);
onBeforeUnmount(() => {
  window.removeEventListener("lanphoto:unauthorized", onUnauthorized);
  window.removeEventListener("lanphoto:license-required", onLicenseRequired);
});
</script>

<template>
  <div class="min-h-screen bg-canvas text-ink">
    <SidebarNav v-if="authenticated" />
    <main :class="{ 'lg:pl-[248px]': authenticated }">
      <RouterView v-slot="{ Component }">
        <Transition name="page" mode="out-in">
          <component :is="Component" />
        </Transition>
      </RouterView>
    </main>
    <LicenseModal v-if="authenticated" />
    <ToastHost />
  </div>
</template>

