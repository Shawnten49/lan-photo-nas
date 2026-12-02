import { createRouter, createWebHistory } from "vue-router";
import { readStoredSession } from "../api/session";
import { i18n } from "../i18n";

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: "/login",
      name: "login",
      component: () => import("../views/LoginView.vue"),
      meta: { titleKey: "auth.title", public: true },
    },
    {
      path: "/",
      redirect: "/dashboard",
    },
    {
      path: "/members",
      name: "members",
      component: () => import("../views/MembersView.vue"),
      meta: { titleKey: "nav.members", adminOnly: true },
    },
    {
      path: "/dashboard",
      name: "dashboard",
      component: () => import("../views/DashboardView.vue"),
      meta: { titleKey: "nav.dashboard" },
    },
    {
      path: "/gallery",
      name: "gallery",
      component: () => import("../views/GalleryView.vue"),
      meta: { titleKey: "nav.timeline" },
    },
    {
      path: "/people",
      name: "people",
      component: () => import("../views/PeopleWall.vue"),
      meta: { titleKey: "nav.people" },
    },
    {
      path: "/people/:clusterId(\\d+)",
      name: "person-detail",
      component: () => import("../views/PersonDetail.vue"),
      meta: { titleKey: "nav.people" },
    },
    {
      path: "/legacy",
      name: "legacy",
      component: () => import("../views/LegacyImporterView.vue"),
      meta: { titleKey: "nav.legacy", adminOnly: true },
    },
    {
      path: "/rules",
      name: "rules",
      component: () => import("../views/ArchiveRulesView.vue"),
      meta: { titleKey: "nav.rules" },
    },
    {
      path: "/:pathMatch(.*)*",
      redirect: "/dashboard",
    },
  ],
  scrollBehavior: () => ({ top: 0 }),
});

router.afterEach((to) => {
  const titleKey = String(to.meta.titleKey ?? "nav.dashboard");
  document.title = `${i18n.global.t(titleKey)} · LanPhotoNAS`;
});

router.beforeEach((to) => {
  const session = readStoredSession();
  if (to.meta.public) {
    return session && to.name === "login" ? "/dashboard" : true;
  }
  if (!session) return { name: "login", query: { redirect: to.fullPath } };
  if (to.meta.adminOnly && !session.user.is_admin) return "/dashboard";
  return true;
});

export default router;

