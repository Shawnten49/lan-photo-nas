import { createRouter, createWebHistory } from "vue-router";
import { readStoredSession } from "../api/session";

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: "/login",
      name: "login",
      component: () => import("../views/LoginView.vue"),
      meta: { title: "成员登录", public: true },
    },
    {
      path: "/",
      redirect: "/dashboard",
    },
    {
      path: "/members",
      name: "members",
      component: () => import("../views/MembersView.vue"),
      meta: { title: "家庭成员", adminOnly: true },
    },
    {
      path: "/dashboard",
      name: "dashboard",
      component: () => import("../views/DashboardView.vue"),
      meta: { title: "概览" },
    },
    {
      path: "/gallery",
      name: "gallery",
      component: () => import("../views/GalleryView.vue"),
      meta: { title: "时光轴" },
    },
    {
      path: "/legacy",
      name: "legacy",
      component: () => import("../views/LegacyImporterView.vue"),
      meta: { title: "历史数据", adminOnly: true },
    },
    {
      path: "/rules",
      name: "rules",
      component: () => import("../views/ArchiveRulesView.vue"),
      meta: { title: "归档规则" },
    },
    {
      path: "/:pathMatch(.*)*",
      redirect: "/dashboard",
    },
  ],
  scrollBehavior: () => ({ top: 0 }),
});

router.afterEach((to) => {
  document.title = `${String(to.meta.title ?? "管理")} · LanPhotoNAS`;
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

