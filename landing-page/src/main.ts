import { createApp } from "vue";
import "@fontsource-variable/manrope";
import App from "./App.vue";
import { applySeo, i18n } from "./i18n";
import "./style.css";

applySeo();

createApp(App).use(i18n).mount("#app");
