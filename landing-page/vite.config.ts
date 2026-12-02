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
        if (url.pathname === "/buy-direct" || url.pathname === "/buy-direct/") {
          request.url = `/buy-direct/index.html${url.search}`;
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
