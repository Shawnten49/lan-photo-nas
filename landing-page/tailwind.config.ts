import type { Config } from "tailwindcss";

export default {
  content: ["./index.html", "./src/**/*.{vue,js,ts,jsx,tsx}"],
  theme: {
    extend: {
      colors: {
        ink: "#0a1020",
        cloud: "#f7f8fc",
        line: "#e5e8f0",
        brand: {
          50: "#eef2ff",
          100: "#e0e7ff",
          200: "#c7d2fe",
          500: "#6366f1",
          600: "#4f46e5",
          700: "#4338ca",
          900: "#312e81",
          950: "#1e1b4b",
        },
      },
      fontFamily: {
        sans: [
          "Manrope",
          "-apple-system",
          "BlinkMacSystemFont",
          "\"SF Pro Display\"",
          "\"PingFang SC\"",
          "\"Microsoft YaHei\"",
          "sans-serif",
        ],
      },
      boxShadow: {
        card: "0 24px 70px -36px rgba(15, 23, 42, 0.32)",
        lift: "0 36px 100px -38px rgba(15, 23, 42, 0.45)",
        blue: "0 18px 38px -18px rgba(79, 70, 229, 0.7)",
      },
      backgroundImage: {
        "hero-grid":
          "linear-gradient(to right, rgba(79, 70, 229, 0.07) 1px, transparent 1px), linear-gradient(to bottom, rgba(79, 70, 229, 0.07) 1px, transparent 1px)",
      },
    },
  },
  plugins: [],
} satisfies Config;
