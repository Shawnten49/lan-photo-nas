<script setup lang="ts">
import { onBeforeUnmount, onMounted } from "vue";
import { RouterView, useRouter } from "vue-router";
import SidebarNav from "./components/SidebarNav.vue";
import ToastHost from "./components/ToastHost.vue";
import { useAuthStore } from "./stores/auth";

const router = useRouter();
const auth = useAuthStore();
const authenticated = auth.isAuthenticated;

function onUnauthorized(): void {
  auth.restoreSession();
  void router.replace("/login");
}

onMounted(() => window.addEventListener("lanphoto:unauthorized", onUnauthorized));
onBeforeUnmount(() => window.removeEventListener("lanphoto:unauthorized", onUnauthorized));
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
    <ToastHost />
  </div>
</template>

