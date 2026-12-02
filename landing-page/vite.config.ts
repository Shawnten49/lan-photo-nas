import { defineConfig, type Plugin } from "vite";
import vue from "@vitejs/plugin-vue";

function directPurchaseRoute(): Plugin {
  return {
    name: "serve-direct-purchase-page",
    configureServer(server) {
      server.middlewares.use((request, _response, next) => {
        if (!request.url) {
          next();
          return;
        }

        const url = new URL(request.url, "http://localhost");
        const purchasePages: Record<string, string> = {
          "/buy-direct": "/buy-direct/index.html",
          "/buy-direct/": "/buy-direct/index.html",
          "/buy-cn": "/buy-cn/index.html",
          "/buy-cn/": "/buy-cn/index.html",
          "/buy-en": "/buy-en/index.html",
          "/buy-en/": "/buy-en/index.html",
        };
        const page = purchasePages[url.pathname];
        if (page) {
          request.url = `${page}${url.search}`;
        }
        next();
      });
    },
  };
}

export default defineConfig({
  plugins: [directPurchaseRoute(), vue()],
  build: {
    outDir: "dist",
    assetsDir: "assets",
    sourcemap: false,
  },
});
